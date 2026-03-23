package com.repoanalyser.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;

@Service
public class RepoAnalysisService {

    private final OllamaService ollamaService;
    private final GitHubFetcherService gitHubFetcherService;
    private final ObjectMapper mapper = new ObjectMapper();

    private static final Set<String> CONFIG_FILE_NAMES = Set.of(
            "pom.xml", "build.gradle", "package.json", "requirements.txt",
            "Cargo.toml", "go.mod", "application.properties", "application.yml",
            "docker-compose.yml", "Dockerfile", "README.md", ".env.example"
    );

    public RepoAnalysisService(OllamaService ollamaService,
                               GitHubFetcherService gitHubFetcherService) {
        this.ollamaService = ollamaService;
        this.gitHubFetcherService = gitHubFetcherService;
    }

    // ── Inner type ─────────────────────────────────────────────────────

    static class FileStructure {
        String filePath;
        String language;
        String className;
        String classType = "class";
        String extendsClass;
        String layer = "unknown";
        boolean isEntityCandidate;
        List<String> annotations = new ArrayList<>();
        List<String> fields      = new ArrayList<>();
        List<String> methods     = new ArrayList<>();
    }

    // ══════════════════════════════════════════════════════════════════
    // Public API
    // ══════════════════════════════════════════════════════════════════

    public String analyseRepo(String repoUrl) {
        String repoPath = extractRepoPath(repoUrl);
        if (repoPath == null) throw new IllegalArgumentException("Invalid GitHub URL: " + repoUrl);

        System.out.println("Fetching files from GitHub: " + repoPath);
        Map<String, String> allFiles = gitHubFetcherService.fetchFiles(repoPath);
        System.out.println("Fetched " + allFiles.size() + " files");

        Map<String, String> configFiles = new LinkedHashMap<>();
        Map<String, String> sourceFiles = new LinkedHashMap<>();
        allFiles.forEach((path, content) -> {
            if (isConfigFile(path)) configFiles.put(path, content);
            else sourceFiles.put(path, content);
        });

        // ── Pass 1: regex structural extraction — zero LLM calls ────────
        List<FileStructure> structures = sourceFiles.entrySet().stream()
                .map(e -> extractStructure(e.getKey(), e.getValue()))
                .filter(fs -> fs != null && fs.className != null)
                .collect(Collectors.toList());
        System.out.println("Pass 1 done: " + structures.size() + " structures extracted");

        // ── Pass 2: DB schema — 1 LLM call on entity files only ─────────
        List<FileStructure> entityFiles = structures.stream()
                .filter(fs -> fs.isEntityCandidate)
                .collect(Collectors.toList());

        String pass2DbJson = "{\"db_type\":\"none\",\"tables\":[]}";
        if (!entityFiles.isEmpty()) {
            Map<String, String> entityContents = new LinkedHashMap<>();
            entityFiles.forEach(fs -> {
                if (allFiles.containsKey(fs.filePath))
                    entityContents.put(fs.filePath, allFiles.get(fs.filePath));
            });
            pass2DbJson = extractDatabaseSchema(repoPath, entityContents);
            System.out.println("Pass 2 done: DB JSON length=" + pass2DbJson.length());
        } else {
            System.out.println("Pass 2 skipped: no entity files detected");
        }

        // ── Pass 3a: Java assembly — no LLM, instant ────────────────────
        JsonNode umlClasses    = buildUmlClassesJson(structures);
        JsonNode umlComponents = buildUmlComponentsJson(structures);
        JsonNode dependencies  = parseDependenciesJson(configFiles);
        String   primaryLang   = detectPrimaryLanguage(structures);
        String   framework     = detectFramework(configFiles);
        String   projectType   = detectProjectType(structures, framework);
        String   architecture  = detectArchitecture(structures);
        System.out.println("Pass 3a done: Java assembly complete [lang=" + primaryLang
                + ", framework=" + framework + ", arch=" + architecture + "]");

        // ── Pass 3b: LLM for only what Java cannot do ────────────────────
        //   • summary (2-3 sentence natural language description)
        //   • key_features (inferred from class names)
        //   • sequence_diagram (inter-layer call flow)
        //   • repo_context (paragraph about architecture)
        // Max output: ~400 tokens → ~80 seconds on CPU vs 1500 tokens = timeout
        String llmJson = callLlmForNarrative(repoPath, structures, configFiles);
        System.out.println("Pass 3b done: LLM narrative complete");

        // ── Merge everything in Java ─────────────────────────────────────
        String finalJson = buildFinalJson(
                llmJson, umlClasses, umlComponents, dependencies,
                primaryLang, framework, projectType, architecture, pass2DbJson);
        System.out.println("Final JSON assembled: " + finalJson.length() + " chars");
        return finalJson;
    }

    public String chat(List<Map<String, String>> messages, String repoContext) {
        String system = "You are an expert software architect who has analysed this repository.\n\n" +
                "REPO CONTEXT:\n" + repoContext + "\n\n" +
                "Answer questions accurately based on the actual code. " +
                "Be concise and reference real class names and file paths.";
        return ollamaService.call(system, messages, 1024);
    }

    // ══════════════════════════════════════════════════════════════════
    // Pass 1 — Regex structural extraction
    // ══════════════════════════════════════════════════════════════════

    private FileStructure extractStructure(String filePath, String content) {
        String lang = detectLanguage(filePath);
        if (lang == null) return null;
        String clean = stripComments(content, lang);

        FileStructure fs = new FileStructure();
        fs.filePath = filePath;
        fs.language = lang;

        switch (lang) {
            case "Java"       -> extractJava(fs, clean);
            case "TypeScript" -> extractTypeScript(fs, clean);
            case "JavaScript" -> extractJavaScript(fs, clean);
            case "Python"     -> extractPython(fs, clean);
            default           -> { return null; }
        }

        if (fs.className == null) return null;
        fs.layer           = detectLayer(fs);
        fs.isEntityCandidate = "entity".equals(fs.layer)
                || ("model".equals(fs.layer) && !fs.fields.isEmpty());
        return fs;
    }

    private void extractJava(FileStructure fs, String content) {
        Matcher cm = Pattern.compile(
                "(?:public|protected|private)?\\s*(?:abstract|final)?\\s*" +
                "(class|interface|enum|record)\\s+(\\w+)" +
                "(?:\\s+extends\\s+(\\w+))?"
        ).matcher(content);
        if (cm.find()) {
            fs.classType    = cm.group(1);
            fs.className    = cm.group(2);
            fs.extendsClass = cm.group(3);
        }
        String top = content.substring(0, Math.min(content.length(), 1000));
        Matcher am = Pattern.compile("@([\\w]+)").matcher(top);
        Set<String> seen = new LinkedHashSet<>();
        while (am.find() && fs.annotations.size() < 12) {
            String a = am.group(1);
            if (!a.equals("Override") && !a.equals("SuppressWarnings") && seen.add(a))
                fs.annotations.add("@" + a);
        }
        Matcher fm = Pattern.compile(
                "(?:private|protected|public)\\s+(?:static\\s+)?(?:final\\s+)?" +
                "([\\w<>\\[\\],? ]+?)\\s+(\\w+)\\s*[;=]"
        ).matcher(content);
        while (fm.find() && fs.fields.size() < 12) {
            String name = fm.group(2);
            if (!name.equals("class") && !name.equals("return"))
                fs.fields.add(name + ": " + fm.group(1).trim());
        }
        Matcher mm = Pattern.compile(
                "(?:public|protected|private)\\s+(?:static\\s+)?(?:final\\s+)?" +
                "([\\w<>\\[\\]]+)\\s+(\\w+)\\s*\\(([^)]*)"
        ).matcher(content);
        while (mm.find() && fs.methods.size() < 12) {
            String name = mm.group(2);
            if (!name.equals("if") && !name.equals("for") && !name.equals("while"))
                fs.methods.add(name + "(" + simplifyParams(mm.group(3)) + "): " + mm.group(1));
        }
    }

    private void extractTypeScript(FileStructure fs, String content) {
        Matcher im = Pattern.compile(
                "(?:export\\s+)?interface\\s+(\\w+)(?:\\s+extends\\s+([\\w,\\s]+))?"
        ).matcher(content);
        if (im.find()) { fs.classType = "interface"; fs.className = im.group(1); fs.extendsClass = im.group(2); }

        if (fs.className == null) {
            Matcher cm = Pattern.compile(
                    "(?:export\\s+)?(?:abstract\\s+)?class\\s+(\\w+)(?:\\s+extends\\s+(\\w+))?"
            ).matcher(content);
            if (cm.find()) { fs.classType = "class"; fs.className = cm.group(1); fs.extendsClass = cm.group(2); }
        }
        if (fs.className == null) {
            Matcher rm = Pattern.compile(
                    "(?:export\\s+default\\s+|export\\s+)?(?:const|function)\\s+(\\w+)"
            ).matcher(content);
            if (rm.find()) {
                boolean isReact = content.contains("React") || content.contains("useState")
                        || content.contains("useEffect") || content.contains("return (");
                fs.classType = isReact ? "component" : "function";
                fs.className = rm.group(1);
            }
        }
        if (fs.className == null) {
            Matcher tm = Pattern.compile("(?:export\\s+)?type\\s+(\\w+)\\s*=").matcher(content);
            if (tm.find()) { fs.classType = "type"; fs.className = tm.group(1); }
        }
        String top = content.substring(0, Math.min(content.length(), 800));
        Matcher dm = Pattern.compile("@([\\w]+)(?:\\([^)]*\\))?").matcher(top);
        Set<String> seen = new LinkedHashSet<>();
        while (dm.find() && fs.annotations.size() < 10) {
            if (seen.add(dm.group(1))) fs.annotations.add("@" + dm.group(1));
        }
        Set<String> keywords = Set.of("return", "const", "let", "var", "import", "export", "extends", "implements");
        Matcher fm = Pattern.compile(
                "(?:(?:private|public|protected|readonly)\\s+)?(\\w+)\\s*[?!]?:\\s*([\\w<>\\[\\]|&, ]+)[;,]"
        ).matcher(content);
        while (fm.find() && fs.fields.size() < 12) {
            if (!keywords.contains(fm.group(1))) fs.fields.add(fm.group(1) + ": " + fm.group(2).trim());
        }
        Set<String> skip = Set.of("if", "for", "while", "switch", "catch");
        Matcher mm = Pattern.compile(
                "(?:async\\s+)?(?:public\\s+|private\\s+|protected\\s+)?(\\w+)\\s*\\([^)]*\\)\\s*(?::\\s*([\\w<>\\[\\]|]+))?\\s*\\{"
        ).matcher(content);
        while (mm.find() && fs.methods.size() < 12) {
            if (!skip.contains(mm.group(1)))
                fs.methods.add(mm.group(1) + "()" + (mm.group(2) != null ? ": " + mm.group(2) : ""));
        }
    }

    private void extractJavaScript(FileStructure fs, String content) {
        Matcher cm = Pattern.compile("(?:export\\s+)?(?:default\\s+)?class\\s+(\\w+)").matcher(content);
        if (cm.find()) { fs.classType = "class"; fs.className = cm.group(1); }
        if (fs.className == null) {
            Matcher rm = Pattern.compile("(?:export\\s+(?:default\\s+)?)?(?:const|function)\\s+(\\w+)").matcher(content);
            if (rm.find()) {
                boolean isReact = content.contains("useState") || content.contains("useEffect")
                        || content.contains("return (") || content.contains("jsx");
                fs.classType = isReact ? "component" : "function";
                fs.className = rm.group(1);
            }
        }
        Set<String> skip = Set.of("if", "for", "while", "switch", "catch", "constructor");
        Matcher mm = Pattern.compile("(?:async\\s+)?(\\w+)\\s*\\([^)]*\\)\\s*\\{").matcher(content);
        while (mm.find() && fs.methods.size() < 10)
            if (!skip.contains(mm.group(1))) fs.methods.add(mm.group(1) + "()");
    }

    private void extractPython(FileStructure fs, String content) {
        Matcher cm = Pattern.compile("^class\\s+(\\w+)(?:\\(([^)]+)\\))?\\s*:", Pattern.MULTILINE).matcher(content);
        if (cm.find()) { fs.classType = "class"; fs.className = cm.group(1); fs.extendsClass = cm.group(2) != null ? cm.group(2).trim() : null; }
        Matcher dm = Pattern.compile("^\\s*@([\\w.]+)", Pattern.MULTILINE).matcher(content);
        while (dm.find() && fs.annotations.size() < 10) fs.annotations.add("@" + dm.group(1));
        Set<String> seen = new LinkedHashSet<>();
        Matcher fm = Pattern.compile("self\\.(\\w+)\\s*(?::\\s*([\\w\\[\\]|]+))?\\s*=").matcher(content);
        while (fm.find() && fs.fields.size() < 12) {
            if (seen.add(fm.group(1)))
                fs.fields.add(fm.group(1) + ": " + (fm.group(2) != null ? fm.group(2) : "any"));
        }
        Matcher mm = Pattern.compile("^\\s+(?:async\\s+)?def\\s+(\\w+)\\s*\\(([^)]*)\\)(?:\\s*->\\s*([\\w\\[\\]|,\\s]+))?\\s*:",
                Pattern.MULTILINE).matcher(content);
        while (mm.find() && fs.methods.size() < 12) {
            String ret = mm.group(3) != null ? ": " + mm.group(3).trim() : "";
            fs.methods.add(mm.group(1) + "()" + ret);
        }
    }

    private String detectLayer(FileStructure fs) {
        Set<String> ann  = new HashSet<>(fs.annotations);
        String      path = fs.filePath.toLowerCase();
        String      name = fs.className != null ? fs.className.toLowerCase() : "";
        if (ann.contains("@Entity") || ann.contains("@Document") || ann.contains("@Table")
                || path.contains("/entity") || path.contains("/entities") || path.contains("/model")
                || name.endsWith("entity")
                || (fs.extendsClass != null && (fs.extendsClass.contains("Model") || fs.extendsClass.contains("Base"))))
            return "entity";
        if (ann.contains("@RestController") || ann.contains("@Controller")
                || path.contains("/controller") || path.contains(".controller.")
                || name.endsWith("controller") || name.endsWith("resource"))
            return "controller";
        if (ann.contains("@Service") || ann.contains("@Injectable")
                || path.contains("/service") || path.contains(".service.")
                || name.endsWith("service"))
            return "service";
        if (ann.contains("@Repository") || path.contains("/repository") || path.contains("/dao")
                || path.contains(".repository.") || name.endsWith("repository") || name.endsWith("repo") || name.endsWith("dao"))
            return "repository";
        if ("component".equals(fs.classType)
                || path.contains("/component") || path.contains("/page") || path.contains("/screen")
                || path.contains("/view") || name.endsWith("component") || name.endsWith("page"))
            return "ui";
        if (name.endsWith("dto") || name.endsWith("request") || name.endsWith("response")
                || name.endsWith("payload") || path.contains("/dto"))
            return "dto";
        if (ann.contains("@Configuration") || ann.contains("@EnableWebSecurity")
                || path.contains("/config") || name.endsWith("config"))
            return "config";
        return "util";
    }

    // ══════════════════════════════════════════════════════════════════
    // Pass 2 — DB schema (focused LLM call on entity files only)
    // ══════════════════════════════════════════════════════════════════

    private String extractDatabaseSchema(String repoPath, Map<String, String> entityFiles) {
        StringBuilder sb = new StringBuilder();
        int total = 0;
        for (Map.Entry<String, String> e : entityFiles.entrySet()) {
            if (total >= 12_000) break;
            int avail = Math.min(e.getValue().length(), Math.min(3000, 12_000 - total));
            sb.append("--- FILE: ").append(e.getKey()).append(" ---\n");
            sb.append(e.getValue(), 0, avail);
            if (e.getValue().length() > avail) sb.append("\n[truncated]");
            sb.append("\n\n");
            total += avail;
        }
        String system = "You are a database schema expert. Respond with ONLY a valid JSON object. No markdown. Start with { end with }.";
        String prompt = "Repository: https://github.com/" + repoPath + "\n\n" +
                "Entity/model files:\n\n" + sb +
                "\nReturn ONLY this JSON:\n" +
                "{\"db_type\":\"PostgreSQL|MySQL|MongoDB|H2|SQLite|none\"," +
                "\"tables\":[{\"name\":\"t\",\"description\":\"purpose\"," +
                "\"columns\":[{\"name\":\"id\",\"type\":\"bigint\",\"is_pk\":true,\"is_fk\":false," +
                "\"constraints\":[\"NOT NULL\"],\"description\":\"pk\"}]," +
                "\"relationships\":[{\"type\":\"OneToMany\",\"target\":\"OtherTable\",\"via\":\"fk_col\"}]}]}";
        try {
            String raw = ollamaService.call(system, List.of(Map.of("role", "user", "content", prompt)), 1024);
            String extracted = extractJsonFromResponse(raw);
            return extracted.equals("{}") ? "{\"db_type\":\"unknown\",\"tables\":[]}" : extracted;
        } catch (Exception e) {
            System.out.println("Pass 2 DB extraction failed: " + e.getMessage());
            return "{\"db_type\":\"unknown\",\"tables\":[]}";
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Pass 3a — Java assembly (zero LLM, instant)
    // ══════════════════════════════════════════════════════════════════

    /** Convert Pass 1 structures → UML class JSON. No LLM needed — we already have everything. */
    private JsonNode buildUmlClassesJson(List<FileStructure> structures) {
        ArrayNode classes = mapper.createArrayNode();
        for (FileStructure fs : structures) {
            if ("config".equals(fs.layer) || "unknown".equals(fs.layer)) continue;
            ObjectNode cls = mapper.createObjectNode();
            cls.put("name", fs.className);
            cls.put("type", fs.classType);
            cls.putNull("extends");
            if (fs.extendsClass != null) cls.put("extends", fs.extendsClass);

            ArrayNode attrs = cls.putArray("attributes");
            for (String field : fs.fields) {
                String[] parts = field.split(": ", 2);
                ObjectNode attr = mapper.createObjectNode();
                attr.put("name", parts[0].trim());
                attr.put("type", parts.length > 1 ? parts[1].trim() : "");
                attr.put("access", "-");
                attrs.add(attr);
            }

            ArrayNode methods = cls.putArray("methods");
            for (String method : fs.methods) {
                int pa = method.indexOf('('), pe = method.indexOf(')'), co = method.lastIndexOf(':');
                ObjectNode m = mapper.createObjectNode();
                m.put("name",        pa > 0 ? method.substring(0, pa) : method);
                m.put("params",      (pa >= 0 && pe > pa) ? method.substring(pa + 1, pe) : "");
                m.put("return_type", (co > pe && co >= 0) ? method.substring(co + 1).trim() : "void");
                m.put("access",      "+");
                methods.add(m);
            }
            classes.add(cls);
        }
        return classes;
    }

    /** Build component diagram from layer groupings — no LLM needed. */
    private JsonNode buildUmlComponentsJson(List<FileStructure> structures) {
        Map<String, List<String>> byLayer = new LinkedHashMap<>();
        for (FileStructure fs : structures) {
            byLayer.computeIfAbsent(fs.layer, k -> new ArrayList<>()).add(fs.className);
        }

        Map<String, String>       layerPresentation = Map.of(
                "controller", "presentation", "ui", "presentation",
                "service",    "business",
                "repository", "data",         "entity", "data",
                "config",     "config",        "dto", "business",
                "util",       "util",          "unknown", "util");
        Map<String, List<String>> layerDeps = Map.of(
                "controller", List.of("service"),
                "service",    List.of("repository"),
                "repository", List.of("entity"),
                "ui",         List.of("service"),
                "dto",        List.of());

        ArrayNode components = mapper.createArrayNode();
        byLayer.forEach((layer, names) -> {
            if (names.isEmpty() || "unknown".equals(layer)) return;
            ObjectNode comp = mapper.createObjectNode();
            comp.put("name",        capitalize(layer) + " Layer");
            comp.put("layer",       layerPresentation.getOrDefault(layer, "other"));
            comp.put("description", "Contains: " + String.join(", ",
                    names.subList(0, Math.min(4, names.size()))));
            ArrayNode deps = comp.putArray("dependencies");
            layerDeps.getOrDefault(layer, List.of()).forEach(deps::add);
            components.add(comp);
        });
        return components;
    }

    /** Parse dependencies from package.json or pom.xml — no LLM needed. */
    private JsonNode parseDependenciesJson(Map<String, String> configFiles) {
        ObjectNode result    = mapper.createObjectNode();
        ObjectNode byCategory = result.putObject("by_category");
        ArrayNode  core      = byCategory.putArray("core");
        ArrayNode  testing   = byCategory.putArray("testing");
        ArrayNode  devtools  = byCategory.putArray("devtools");
        ArrayNode  ui        = byCategory.putArray("ui");

        Set<String> TEST_KEYS = Set.of("test", "jest", "jasmine", "mocha", "chai", "vitest", "spec", "cypress");
        Set<String> UI_KEYS   = Set.of("ui", "tailwind", "bootstrap", "material", "antd", "chakra", "radix",
                                        "styled", "emotion", "sass", "css");

        // package.json
        String pkgJson = configFiles.values().stream()
                .filter(c -> {
                    try { mapper.readTree(c).has("name"); return true; } catch (Exception e) { return false; }
                })
                .findFirst().orElse(null);

        String pkgContent = findConfigByName(configFiles, "package.json");
        if (pkgContent != null) {
            try {
                JsonNode pkg = mapper.readTree(pkgContent);
                pkg.path("dependencies").fields().forEachRemaining(entry -> {
                    String n = entry.getKey().toLowerCase();
                    ObjectNode dep = mapper.createObjectNode();
                    dep.put("name", entry.getKey()); dep.put("version", entry.getValue().asText());
                    if (TEST_KEYS.stream().anyMatch(n::contains))      testing.add(dep);
                    else if (UI_KEYS.stream().anyMatch(n::contains))   ui.add(dep);
                    else                                                core.add(dep);
                });
                pkg.path("devDependencies").fields().forEachRemaining(entry -> {
                    ObjectNode dep = mapper.createObjectNode();
                    dep.put("name", entry.getKey()); dep.put("version", entry.getValue().asText());
                    devtools.add(dep);
                });
            } catch (Exception e) {
                System.out.println("package.json parse error: " + e.getMessage());
            }
        }

        // pom.xml (regex-based)
        String pomContent = findConfigByName(configFiles, "pom.xml");
        if (pomContent != null) {
            Matcher m = Pattern.compile(
                    "<dependency>[\\s\\S]*?<artifactId>([^<]+)</artifactId>[\\s\\S]*?(?:<version>([^<]+)</version>)?[\\s\\S]*?</dependency>"
            ).matcher(pomContent);
            while (m.find()) {
                String artifactId = m.group(1).trim();
                String version    = m.group(2) != null ? m.group(2).trim() : "";
                ObjectNode dep    = mapper.createObjectNode();
                dep.put("name", artifactId); dep.put("version", version);
                String al = artifactId.toLowerCase();
                if (TEST_KEYS.stream().anyMatch(al::contains)) testing.add(dep);
                else                                            core.add(dep);
            }
        }
        return result;
    }

    private String detectPrimaryLanguage(List<FileStructure> structures) {
        Map<String, Long> counts = structures.stream()
                .filter(fs -> fs.language != null)
                .collect(Collectors.groupingBy(fs -> fs.language, Collectors.counting()));
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Unknown");
    }

    private String detectFramework(Map<String, String> configFiles) {
        String pkg = findConfigByName(configFiles, "package.json");
        if (pkg != null) {
            String lower = pkg.toLowerCase();
            if (lower.contains("\"next\""))           return "Next.js";
            if (lower.contains("\"nuxt\""))           return "Nuxt.js";
            if (lower.contains("\"@angular/core\""))  return "Angular";
            if (lower.contains("\"vue\""))            return "Vue.js";
            if (lower.contains("\"react\""))          return "React";
            if (lower.contains("\"express\""))        return "Express.js";
            if (lower.contains("\"fastify\""))        return "Fastify";
            if (lower.contains("\"nestjs\"") || lower.contains("\"@nestjs/core\"")) return "NestJS";
        }
        String pom = findConfigByName(configFiles, "pom.xml");
        if (pom != null) {
            String lower = pom.toLowerCase();
            if (lower.contains("spring-boot"))  return "Spring Boot";
            if (lower.contains("quarkus"))      return "Quarkus";
            if (lower.contains("micronaut"))    return "Micronaut";
        }
        String req = findConfigByName(configFiles, "requirements.txt");
        if (req != null) {
            String lower = req.toLowerCase();
            if (lower.contains("django"))   return "Django";
            if (lower.contains("fastapi"))  return "FastAPI";
            if (lower.contains("flask"))    return "Flask";
        }
        return "Unknown";
    }

    private String detectProjectType(List<FileStructure> structures, String framework) {
        boolean hasUi         = structures.stream().anyMatch(f -> "ui".equals(f.layer));
        boolean hasController = structures.stream().anyMatch(f -> "controller".equals(f.layer));
        boolean hasRepository = structures.stream().anyMatch(f -> "repository".equals(f.layer));
        if (hasUi && !hasController)       return "Frontend SPA";
        if (hasUi && hasController)        return "Full-Stack Web App";
        if (hasController && hasRepository) return "REST API / Backend";
        if (hasController)                 return "Web API";
        return "Library / Utility";
    }

    private String detectArchitecture(List<FileStructure> structures) {
        boolean hasController  = structures.stream().anyMatch(f -> "controller".equals(f.layer));
        boolean hasService     = structures.stream().anyMatch(f -> "service".equals(f.layer));
        boolean hasRepository  = structures.stream().anyMatch(f -> "repository".equals(f.layer));
        boolean hasEntity      = structures.stream().anyMatch(f -> "entity".equals(f.layer));
        if (hasController && hasService && hasRepository && hasEntity) return "Layered (MVC + Repository)";
        if (hasController && hasService && hasRepository)              return "Layered (MVC)";
        if (hasController && hasService)                               return "MVC";
        if (structures.stream().anyMatch(f -> "ui".equals(f.layer)))  return "Component-Based";
        return "Modular";
    }

    // ══════════════════════════════════════════════════════════════════
    // Pass 3b — LLM for narrative only (~400 tokens max)
    // ══════════════════════════════════════════════════════════════════

    private String callLlmForNarrative(String repoPath,
                                       List<FileStructure> structures,
                                       Map<String, String> configFiles) {

        // Compact class list — just names and layers, no fields/methods
        // Keeps prefill small: fewer input tokens = faster first-token time
        StringBuilder classList = new StringBuilder();
        structures.forEach(fs -> classList
                .append("[").append(fs.layer).append("] ")
                .append(fs.classType).append(" ").append(fs.className).append("\n"));

        // Trim to 2000 chars max — prefill on CPU at 30 tok/s = 17 seconds worst case
        String classListStr = classList.length() > 2000
                ? classList.substring(0, 2000) + "...\n"
                : classList.toString();

        String system = "You are an expert software architect. " +
                "Respond ONLY with a valid JSON object. No markdown. Start with { end with }.";

        String prompt = "Repository: https://github.com/" + repoPath + "\n\n" +
                "CLASS LIST (auto-extracted):\n" + classListStr + "\n" +
                "Return ONLY this JSON with exactly these 4 keys:\n" +
                "{\n" +
                "  \"summary\": \"2-3 sentence description of what this project does\",\n" +
                "  \"key_features\": [\"feature1\", \"feature2\", \"feature3\"],\n" +
                "  \"sequence_diagram\": \"ComponentA -> ComponentB: action\\nComponentB --> ComponentA: result\",\n" +
                "  \"repo_context\": \"one paragraph about architecture and data flow using the actual class names above\"\n" +
                "}";

        try {
            // 400 tokens ≈ 80-130 seconds on CPU — well under 5-minute readTimeout
            String raw = ollamaService.call(system,
                    List.of(Map.of("role", "user", "content", prompt)), 400);
            return extractJsonFromResponse(raw);
        } catch (Exception e) {
            System.out.println("LLM narrative failed: " + e.getMessage());
            return "{\"summary\":\"Analysis failed.\",\"key_features\":[],"
                    + "\"sequence_diagram\":\"\",\"repo_context\":\"\"}";
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Merge — build final JSON entirely in Java
    // ══════════════════════════════════════════════════════════════════

    private String buildFinalJson(String llmJson,
                                  JsonNode umlClasses, JsonNode umlComponents,
                                  JsonNode dependencies,
                                  String primaryLang, String framework,
                                  String projectType, String architecture,
                                  String pass2DbJson) {
        try {
            JsonNode   llm  = mapper.readTree(llmJson);
            ObjectNode root = mapper.createObjectNode();

            // overview
            ObjectNode overview = root.putObject("overview");
            overview.put("summary",          llm.path("summary").asText(""));
            overview.put("primary_language", primaryLang);
            overview.put("framework",        framework);
            overview.put("architecture",     architecture);
            overview.put("project_type",     projectType);
            JsonNode kf = llm.path("key_features");
            overview.set("key_features", kf.isMissingNode() ? mapper.createArrayNode() : kf);

            // uml
            ObjectNode uml = root.putObject("uml");
            uml.set("classes", umlClasses);
            uml.put("sequence_diagram", llm.path("sequence_diagram").asText(""));
            uml.set("components", umlComponents);

            // database (from Pass 2)
            JsonNode db = mapper.readTree(pass2DbJson);
            root.set("database", db.has("database") ? db.get("database") : db);

            // dependencies (from Java parsing)
            root.set("dependencies", dependencies);

            // repo_context
            root.put("repo_context", llm.path("repo_context").asText(""));

            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);

        } catch (Exception e) {
            System.out.println("buildFinalJson error: " + e.getMessage());
            return llmJson;
        }
    }

    // ══════════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════════

    private String findConfigByName(Map<String, String> configFiles, String filename) {
        return configFiles.entrySet().stream()
                .filter(e -> e.getKey().endsWith("/" + filename) || e.getKey().equals(filename))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private String detectLanguage(String filePath) {
        if (filePath.endsWith(".java") || filePath.endsWith(".kt")) return "Java";
        if (filePath.endsWith(".ts")   || filePath.endsWith(".tsx")) return "TypeScript";
        if (filePath.endsWith(".js")   || filePath.endsWith(".jsx")) return "JavaScript";
        if (filePath.endsWith(".py"))  return "Python";
        return null;
    }

    private boolean isConfigFile(String filePath) {
        String name = filePath.substring(filePath.lastIndexOf('/') + 1);
        return CONFIG_FILE_NAMES.contains(name);
    }

    private String stripComments(String content, String lang) {
        if ("Python".equals(lang)) return content.replaceAll("#[^\n]*", "");
        return content.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\n]*", "");
    }

    private String simplifyParams(String params) {
        if (params == null || params.isBlank()) return "";
        return Arrays.stream(params.split(","))
                .map(p -> { String[] pts = p.trim().split("\\s+"); return pts.length > 1 ? pts[pts.length - 2] : pts[0]; })
                .filter(s -> !s.isBlank())
                .collect(Collectors.joining(", "));
    }

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private String extractJsonFromResponse(String raw) {
        if (raw == null || raw.isBlank()) return "{}";
        String stripped = raw.replaceAll("(?s)```json\\s*", "").replaceAll("(?s)```\\s*", "").trim();
        int start = stripped.indexOf('{'), end = stripped.lastIndexOf('}');
        if (start != -1 && end != -1 && end > start) return stripped.substring(start, end + 1);
        System.out.println("WARNING: Could not extract JSON. Raw(200): "
                + raw.substring(0, Math.min(200, raw.length())));
        return "{}";
    }

    private String extractRepoPath(String url) {
        Matcher m = Pattern.compile("github\\.com/([\\w.\\-]+/[\\w.\\-]+)").matcher(url);
        if (!m.find()) return null;
        return m.group(1).replaceAll("\\.git$", "");
    }
}
