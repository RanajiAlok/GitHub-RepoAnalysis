# GitHub Repo Analyser

An intelligent full-stack tool that analyzes any GitHub repository and generates UML diagrams, database schemas, dependency graphs, and an AI-powered chat assistant — all from a single URL.

![Tech Stack](https://img.shields.io/badge/Backend-Spring%20Boot%204-6DB33F?logo=spring) ![Frontend](https://img.shields.io/badge/Frontend-React%2019-61DAFB?logo=react) ![LLM](https://img.shields.io/badge/LLM-Ollama%20%2F%20Llama%203.1-ff6b35) ![Java](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk)

---

## Features

- **Repository Overview** — Detects primary language, framework, architecture pattern, and key features
- **UML Diagrams** — Generates class diagrams, sequence flow diagrams, and component architecture views
- **Database Schema** — Extracts tables, columns, data types, and relationships from entity/model files
- **Dependency Analysis** — Identifies frameworks and library dependencies from build configuration files
- **AI Chat Assistant** — Ask any question about the analyzed codebase using an LLM with full repository context

### Analysis Pipeline

The backend uses a three-pass approach for accuracy and efficiency:

1. **Pass 1 — Structural Extraction (Regex)**: Parses class definitions, methods, attributes, annotations, and inheritance without any LLM calls
2. **Pass 2 — Schema Extraction (LLM)**: Targets entity/model files only for a focused database schema analysis
3. **Pass 3 — Assembly**: Combines all extracted data into structured JSON for UML, components, and metadata; builds repository context for the chat assistant

---

## Tech Stack

| Layer    | Technology                              |
|----------|-----------------------------------------|
| Frontend | React 19, Vite 8, JSX                   |
| Backend  | Java 17, Spring Boot 4, Maven           |
| LLM      | Ollama (local) with `llama3.1` model    |
| API      | GitHub REST API v2022-11-28             |

---

## Prerequisites

- **Java 17**
- **Maven**
- **Node.js** (v16 or later)
- **Ollama** running locally with the `llama3.1` model pulled

```bash
# Install and start Ollama
ollama pull llama3.1
ollama serve
```

- **GitHub Personal Access Token** *(optional but recommended to avoid rate limits)*

---

## Getting Started

### 1. Clone the repository

```bash
git clone https://github.com/<your-username>/Github_repo_analyser.git
cd Github_repo_analyser
```

### 2. Configure environment

Set your GitHub token as an environment variable (optional):

```bash
export GITHUB_TOKEN=your_github_personal_access_token
```

### 3. Start the backend

```bash
cd Backend
mvn clean install
mvn spring-boot:run
```

Backend runs on **http://localhost:8080**

### 4. Start the frontend

```bash
cd frontend
npm install
npm run dev
```

Frontend runs on **http://localhost:5173**

Open your browser and navigate to `http://localhost:5173`, enter any GitHub repository URL, and click **Analyse**.

---

## API Endpoints

| Method | Endpoint       | Description                                      |
|--------|----------------|--------------------------------------------------|
| GET    | `/api/health`  | Health check                                     |
| POST   | `/api/analyse` | Analyze a repository — body: `{ "repoUrl": "" }` |
| POST   | `/api/chat`    | Chat with AI — body: `{ "message": "", "repoContext": "" }` |

### Example request

```bash
curl -X POST http://localhost:8080/api/analyse \
  -H "Content-Type: application/json" \
  -d '{"repoUrl": "https://github.com/owner/repo"}'
```

### Response structure

```json
{
  "overview":      { "language", "framework", "architecture", "features", "summary" },
  "uml":           { "classes", "sequences", "components" },
  "database":      { "type", "tables" },
  "dependencies":  { "frameworks", "packages" },
  "repo_context":  "..."
}
```

---

## Configuration

### Backend (`Backend/src/main/resources/application.properties`)

| Property                    | Default                    | Description                     |
|-----------------------------|----------------------------|---------------------------------|
| `server.port`               | `8080`                     | API server port                 |
| `ollama.base-url`           | `http://localhost:11434`   | Ollama server URL               |
| `ollama.model`              | `llama3.1`                 | LLM model to use                |
| `ollama.num-thread`         | `10`                       | CPU threads for inference       |
| `ollama.num-ctx`            | `4096`                     | Context window size (tokens)    |
| `github.token`              | *(env: GITHUB_TOKEN)*      | GitHub API token                |
| `spring.mvc.async.request-timeout` | `120000`          | Request timeout (ms)            |

### Frontend (`frontend/vite.config.js`)

The Vite dev server proxies all `/api` requests to `http://localhost:8080` automatically.

---

## Project Structure

```
Github_repo_analyser/
├── Backend/
│   └── src/main/java/com/repoanalyser/backend/
│       ├── BackendApplication.java       # Spring Boot entry point
│       ├── config/WebConfig.java         # CORS configuration
│       ├── controller/AnalyserController.java
│       ├── service/
│       │   ├── RepoAnalysisService.java  # Core analysis pipeline
│       │   ├── GitHubFetcherService.java # GitHub API integration
│       │   └── OllamaService.java        # LLM integration (SSE streaming)
│       └── model/
│           ├── AnalyseRequest.java
│           └── ChatRequest.java
└── frontend/
    └── src/
        ├── App.jsx                       # Root component & tab routing
        ├── components/
        │   ├── OverviewPanel.jsx
        │   ├── UMLPanel.jsx              # Class / Sequence / Component tabs
        │   ├── DatabasePanel.jsx
        │   ├── DepsPanel.jsx
        │   └── ChatAssistant.jsx         # Streaming AI chat UI
        ├── hooks/
        │   ├── useRepoAnalysis.js
        │   └── useChat.js
        └── api/
            ├── analyseRepo.js
            └── chatAssistant.js
```

---

## Development

### Frontend commands

```bash
npm run dev      # Start dev server with HMR
npm run build    # Production build (output: frontend/dist/)
npm run lint     # Run ESLint
```

### Backend commands

```bash
mvn spring-boot:run          # Start with hot reload (DevTools)
mvn clean package            # Build executable JAR
java -jar target/Backend-0.0.1-SNAPSHOT.jar  # Run production JAR
```

---

## Limitations

- **File limits**: Fetches up to 25 files, max 15 KB per file, max 2000 chars per file for LLM context
- **Supported languages**: Java, Python, JavaScript, TypeScript, Go, Rust, C++, Ruby, PHP, and more
- **LLM dependency**: Requires Ollama running locally; inference speed depends on your hardware
- **Private repositories**: Requires a GitHub token with appropriate read permissions

---

## License

MIT License — see [LICENSE](LICENSE) for details.
