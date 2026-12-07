# AI Job Search and Career Agent - EECS 3311

A career assistant for software engineering students. It extracts skills from a resume, matches them to job postings, tailors cover letters, tracks applications through a pipeline, raises deadline alerts, generates interview prep, optimizes resume bullets, runs mock interviews and shows analytics. A Gemini-powered agent can plan and call these tools from one request. It has a Next.js GUI and a CLI, both on one Java backend.

## Stage 2 - how to run

Where things are: `backend/` (Java, package `com.careeragent`), `frontend/` (Next.js), `stage1/` (design documents), `stage2/` (report, UMLet diagrams, demo videos).

### Prerequisites

- JDK 21 or newer and Maven 3.9 or newer
- Node.js 20 or newer (with npm)
- A Gemini API key from Google AI Studio (the free tier works)

### Configure the API key locally

Copy the example file and put your own key in the copy. The real file is ignored by git and must never be committed.

    copy .env.example .env

Open `.env` and set `LLM_API_KEY` to your key and `LLM_MODEL` to the Gemini model you want to use. The file belongs in the repository root. The automated tests use a mock LLM and need no key.

### Run the automated tests

    cd backend
    mvn test

### Run the GUI

Start the backend API (port 7070), then the web app, in two terminals.

    cd backend
    mvn -q exec:java "-Dexec.mainClass=com.careeragent.Main" "-Dexec.args=serve"

    cd frontend
    npm install
    npm run dev

Open http://localhost:3000. Pages: dashboard, resume, jobs, skills, tailor, pipeline, bullets, prep, interview, agent.

### Run the CLI

    cd backend
    mvn -q exec:java "-Dexec.mainClass=com.careeragent.Main"

Type `help` to list the commands (agent, alerts, ask, bullet, export, interview, job, prep, resume, stats, track).

### Standalone CLI (runnable jar)

Build the jar once (this skips the tests; run them with `mvn test`):

    cd backend
    mvn -q -DskipTests package
    cd ..

This creates `backend/target/career-agent.jar`. Run it from the repository root so it finds `.env` (it also finds `../.env` when started from `backend/`). The deterministic commands work without an API key; the agent, `ask`, prep, bullets and interview commands need one.

| Option | What it does |
| --- | --- |
| (no arguments) | Interactive session. Type `help` for commands and `exit` to quit. |
| `<command> [args]` | Run one command and exit, for example `track list`. |
| `--input <file>` or `-i` | Send the whole file to the agent as one request and print the answer. Use `-` to read standard input. |
| `--script <file>` or `-s` | Run one CLI command per line. Blank lines and lines starting with `#` are skipped, `exit` stops early, and all lines share one session. Use `-` to read standard input. |
| `serve [port]` | Start the HTTP API used by the GUI (default port 7070). |
| `--help` or `-h` | Show the usage text. |

Exit codes: 0 success, 1 AI or runtime failure, 2 usage or file error.

Examples, from the repository root:

    java -jar backend/target/career-agent.jar --input examples/task.txt
    java -jar backend/target/career-agent.jar --script examples/session.txt
    java -jar backend/target/career-agent.jar track list
    echo Extract the skills from: Java, SQL and Docker | java -jar backend/target/career-agent.jar --input -

`examples/task.txt` is a plain-language request for the agent (needs the Gemini key). `examples/session.txt` is a script of deterministic commands (add applications, move one through the pipeline, show analytics) and works without a key. Data is kept in memory, so separate one-shot runs do not remember each other; use `--script` or the interactive session for multi-step work.
### Example usage

In the GUI, open the Resume page, paste resume text or upload a PDF, then use Jobs to import a posting, Skills to see the match, and Tailor to generate a cover letter and export the package. In the CLI, the same features are available through the commands above.

### Notes

- Data (applications, alerts, deadlines, interview sessions) is kept in memory and resets when the backend restarts.
- The free Gemini tier sometimes returns 429 or 503 errors or non-JSON output; retrying usually works.
- Full Stage 2 report: `stage2/stage2-report.pdf`. Demo videos: `stage2/videos/`. UMLet diagrams: `stage2/diagrams/umlet/`.

---
## Stage 1 design documentation (original design; the Stage 2 report lists the changes)
Stage 1 (Software and Agent Design) documentation for the AI Job Search and Career Agent. The system acts as an intelligent career counselor for software engineering students. It has a Next.js/React/Tailwind web GUI and a CLI, a Java backend with PostgreSQL persistence, and uses **Gemini 3.1 Pro** (via the Gemini API) for AI features and agent planning.

## Stage 1 Report - Table of Contents

Please read the files in this order. Together they form the complete Stage 1 report.

| # | Section | File |
|---|---|---|
| 1 | Project overview (problem, users, agent, LLM, architecture) and feature specifications F01-F12 | [stage1/stage1_part1.md](./stage1/stage1_part1.md) |
| 2 | UML class diagram (Views A-D), pattern participant map, design principles | [stage1/diagrams/stage1_class_diagram.md](./stage1/diagrams/stage1_class_diagram.md) |
| 3 | UML use-case diagram and use-case descriptions UC-01 to UC-12 | [stage1/diagrams/stage1_use_cases.md](./stage1/diagrams/stage1_use_cases.md) |
| 4 | Sequence diagrams SD-01 to SD-13 | [stage1/diagrams/stage1_sequence_diagrams.md](./stage1/diagrams/stage1_sequence_diagrams.md) |
| 5 | Design pattern explanations (7 patterns) | [stage1/stage1_part2.md](./stage1/stage1_part2.md) |
| 6 | Feature-to-design traceability table | [stage1/stage1_part3.md](./stage1/stage1_part3.md) |
| 7 | Feature implementation explanations | [stage1/stage1_part4.md](./stage1/stage1_part4.md) |

All diagrams are UMLet diagrams. Sources (`.uxf`) and exported images (`.png`) are in [stage1/diagrams/umlet/](./stage1/diagrams/umlet/).

## Quick Summary

- **Features:** 12 (7 AI-based or hybrid, 5 deterministic), each with a use case, sequence diagram and classes in the traceability table.
- **Interfaces:** GUI (Next.js) and CLI (Command pattern).
- **Design patterns:** Strategy, Factory Method, State, Facade, Observer, Command, Adapter.
- **Agent behavior:** Planner, ToolManager with 6 tools, MemoryManager, ResponseValidator, and replanning on failure.

## Stage 3: KUMA evaluation

Requirements: Java 21, Maven, Docker, and the KUMA-Java template in `stage3/course-demo`.

Build and test:
    cd backend
    mvn test
    mvn -q package -DskipTests
    Copy-Item target\career-agent.jar ..\stage3\course-demo\my-agent.jar -Force

Build the image and run preflight:
    cd ..\stage3\course-demo
    docker build -t java-agent-eval:course .
    (run the preflight command from READ-ME-FIRST.txt with LLM_API_KEY and LLM_MODEL set)

Environment variables (never commit values): KUMA_API_KEY, LLM_API_KEY,
LLM_MODEL (default gemini-3.5-flash-lite), KUMA_MAX_STEPS=3.

Run one official Case (repeat for ten distinct run IDs):
    docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e LLM_MODEL -e KUMA_MAX_STEPS `
      --mount type=bind,source=$PWD/results,target=/results java-agent-eval:course

The agent's evaluation entry point is `java -jar my-agent.jar --eval-session`
(`com.careeragent.eval.EvalSession`). Agent profile: `stage3/course-demo/requirement.md`.
Results are written to `results/`, which is not committed. Shareable evidence is in
`stage3/evidence/`. The report is `stage3/stage3-report.docx`.
## Stage 3: KUMA evaluation

Requirements: Java 21, Maven, Docker, and the KUMA-Java template in `stage3/course-demo`.

Build and test:

    cd backend
    mvn test
    mvn -q package -DskipTests
    Copy-Item target\career-agent.jar ..\stage3\course-demo\my-agent.jar -Force

Build the image and run preflight (use the preflight command from `stage3/course-demo/READ-ME-FIRST.txt` with LLM_API_KEY and LLM_MODEL set):

    cd ..\stage3\course-demo
    docker build -t java-agent-eval:course .

Environment variables (never commit values): KUMA_API_KEY, LLM_API_KEY, LLM_MODEL (default gemini-3.5-flash-lite), KUMA_MAX_STEPS=3.

Run one official Case (repeat for ten distinct run IDs):

    docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e LLM_MODEL -e KUMA_MAX_STEPS --mount type=bind,source=$PWD/results,target=/results java-agent-eval:course

The evaluation entry point is `java -jar my-agent.jar --eval-session` (`com.careeragent.eval.EvalSession`). The agent profile is `stage3/course-demo/requirement.md`. `results/` is not committed. Shareable evidence is in `stage3/evidence/`, and the report is `stage3/stage3-report.pdf`.
