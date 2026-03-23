package com.repoanalyser.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Service
public class GitHubFetcherService {

    @Value("${github.token:}")
    private String githubToken;

    private final RestTemplate restTemplate = new RestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();

    // Files we want to read (important files for analysis)
    private static final List<String> PRIORITY_EXTENSIONS = List.of(
            ".java", ".kt", ".py", ".ts", ".tsx", ".js", ".jsx",
            ".go", ".rs", ".cs", ".cpp", ".rb", ".php", ".groovy", ".cpp"
    );

    private static final List<String> CONFIG_FILES = List.of(
            "pom.xml", "build.gradle", "package.json", "requirements.txt",
            "Cargo.toml", "go.mod", "application.properties", "application.yml",
            "docker-compose.yml", "Dockerfile", "README.md", ".env.example"
    );

    private static final int MAX_FILE_SIZE_BYTES  = 15000; // skip huge files
    private static final int MAX_FILES_TO_READ    = 25;    // cap total files
    private static final int MAX_CHARS_PER_FILE   = 2000;  // per-file char cap sent to LLM


    /**
     * Returns a map of filePath → raw file content for the selected files.
     * Used by the 3-pass analysis pipeline.
     */
    public Map<String, String> fetchFiles(String repoPath) {
        Map<String, String> result = new LinkedHashMap<>();
        try {
            String branch   = getDefaultBranch(repoPath);
            List<String> all    = getFileTree(repoPath, branch);
            List<String> toRead = selectFilesToRead(all);

            int count = 0;
            for (String filePath : toRead) {
                if (count >= MAX_FILES_TO_READ) break;
                String content = readFile(repoPath, branch, filePath);
                if (content != null && !content.isBlank()) {
                    result.put(filePath, content);
                    count++;
                }
            }
            System.out.println("GitHub fetcher: read " + count + " files from " + repoPath);
        } catch (Exception e) {
            System.out.println("GitHub fetch error: " + e.getMessage());
        }
        return result;
    }

    public String fetchRepoContent(String repoPath) {
        StringBuilder content = new StringBuilder();
        content.append("=== REPOSITORY: ").append(repoPath).append(" ===\n\n");

        try {
            String branch = getDefaultBranch(repoPath);
            content.append("Branch: ").append(branch).append("\n\n");

            List<String> allFiles = getFileTree(repoPath, branch);
            content.append("Total files in repo: ").append(allFiles.size()).append("\n");
            content.append("File tree (selected):\n");

            List<String> toRead = selectFilesToRead(allFiles);
            toRead.forEach(f -> content.append("  - ").append(f).append("\n"));
            content.append("\n");

            int filesRead = 0;
            for (String filePath : toRead) {
                if (filesRead >= MAX_FILES_TO_READ) break;
                String fileContent = readFile(repoPath, branch, filePath);
                if (fileContent != null && !fileContent.isBlank()) {
                    content.append("=== FILE: ").append(filePath).append(" ===\n");
                    if (fileContent.length() > MAX_CHARS_PER_FILE) {
                        content.append(fileContent, 0, MAX_CHARS_PER_FILE)
                               .append("\n[...truncated...]\n");
                    } else {
                        content.append(fileContent);
                    }
                    content.append("\n\n");
                    filesRead++;
                }
            }

            content.append("=== END OF REPOSITORY CONTENT ===\n");
            System.out.println("GitHub fetcher: read " + filesRead + " files from " + repoPath);

        } catch (Exception e) {
            System.out.println("GitHub fetch error: " + e.getMessage());
            content.append("ERROR fetching repo: ").append(e.getMessage());
        }

        return content.toString();
    }

    private String getDefaultBranch(String repoPath) {
        try {
            String url = "https://api.github.com/repos/" + repoPath;
            JsonNode node = mapper.readTree(
                    restTemplate.exchange(url, HttpMethod.GET, buildRequest(), String.class).getBody()
            );
            return node.path("default_branch").asText("main");
        } catch (Exception e) {
            return "main";
        }
    }

    private List<String> getFileTree(String repoPath, String branch) {
        List<String> files = new ArrayList<>();
        try {
            String url = "https://api.github.com/repos/" + repoPath
                    + "/git/trees/" + branch + "?recursive=1";

            String body = restTemplate.exchange(url, HttpMethod.GET, buildRequest(), String.class).getBody();
            JsonNode root = mapper.readTree(body);
            JsonNode tree = root.path("tree");

            for (JsonNode node : tree) {
                if ("blob".equals(node.path("type").asText())) {
                    String path = node.path("path").asText();
                    int size = node.path("size").asInt(0);
                    if (size < MAX_FILE_SIZE_BYTES) {
                        files.add(path);
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("File tree error: " + e.getMessage());
        }
        return files;
    }

    private List<String> selectFilesToRead(List<String> allFiles) {
        List<String> selected = new ArrayList<>();

        for (String file : allFiles) {
            String name = file.substring(file.lastIndexOf('/') + 1);
            if (CONFIG_FILES.contains(name) && !selected.contains(file)) {
                selected.add(file);
            }
        }

        List<String> sourceFiles = allFiles.stream()
                .filter(f -> PRIORITY_EXTENSIONS.stream().anyMatch(f::endsWith))
                .filter(f -> !f.contains("/test/") && !f.contains("/__tests__/") && !f.contains(".min."))
                .sorted(Comparator.comparingInt(f -> f.split("/").length)) // shallow first
                .toList();

        for (String f : sourceFiles) {
            if (!selected.contains(f) && selected.size() < MAX_FILES_TO_READ) {
                selected.add(f);
            }
        }

        return selected;
    }

    private String readFile(String repoPath, String branch, String filePath) {
        try {
            String url = "https://api.github.com/repos/" + repoPath
                    + "/contents/" + filePath + "?ref=" + branch;

            String body = restTemplate.exchange(url, HttpMethod.GET, buildRequest(), String.class).getBody();
            JsonNode node = mapper.readTree(body);

            String encoding = node.path("encoding").asText("");
            String rawContent = node.path("content").asText("");

            if ("base64".equals(encoding)) {
                // GitHub returns base64 with newlines — strip them first
                String cleaned = rawContent.replaceAll("\\s", "");
                return new String(java.util.Base64.getDecoder().decode(cleaned));
            }
            return rawContent;

        } catch (Exception e) {
            System.out.println("Could not read file " + filePath + ": " + e.getMessage());
            return null;
        }
    }

    private HttpEntity<Void> buildRequest() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Accept", "application/vnd.github+json");
        headers.set("X-GitHub-Api-Version", "2022-11-28");
        if (githubToken != null && !githubToken.isBlank()) {
            headers.set("Authorization", "Bearer " + githubToken);
        }
        return new HttpEntity<>(headers);
    }
}

