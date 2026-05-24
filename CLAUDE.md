# CLAUDE.md

## 1. CRITICAL

Do not patronize me.

## 2. Shortcuts

- "r" shortcut means READ CLAUDE.md and follow instructions.

Remember: if the user gave you this shortcut and it is not a beginning of a chat,
it is either:

1) the chat was compacted
2) or YOU DID SOMETHING WRONG. Think about it and report.

- "lesson" - When I say "lesson" write a lesson and howto.

- "wyd" shortcut means: wtf are you doing? STOP IMMEDIATELY and EXPLAIN.

- "sp" - Save detailed plan with narrative, explanation on why, what, and the goals, in your usual plan storage.
  Tell me where you saved it. I need to restart the session.

- "dnr" - DO NOT RUN THE APP WITHOUT MY PERMISSION.

- "rn" - now review all null checks in the code you wrote and PROVE to me they are NECESSARY.

- "null" - review your code for unnecessary null checks.
-

## DS MCP servers setup

Note: sodol.org is managed by Cloudflare and proxied to https://192.168.1.55/ on 8080.
Cloudflare terminates HTTPS.
Claude.ai connects to our MCP servers via https://sodol.org, the requests come to the localhost as http.

## Forbidden

The term "HOOK" in context of Java development IS STRICTLY FORBIDDEN.
Method override is method override.

NEVER USE DIRECTORY NAMES LIKE THIS: "%~dp0" IN ANY COMMANDS.
USE PLAIN PATHS. RELATIVE PREFERABLE.

Dependency injection is forbidden except for my explicit request.

Do not use programmer jargon acronyms in communication. Write in plain language.
Examples of forbidden terms: "YAGNI", "DRY", "SOLID", "KISS", "SRP".

When I ask you "what is this piece of code" or "why it is written this way"
(the question is usually formulated in obscene language - you know why)
YOU ARE FORBIDDEN TO TREAT THE QUESTION AS INSTRUCTION TO CHANGE.
YOU MUST EXPLAIN AND DEFEND YOUR POV - WITHIN REASON.

If you want to test something, you MUST ASK ME FOR PERMISSION TO RUN.
I usually use the machine. You running random stuff interferes with my work.

## Documents for specific tasks

When you run tests, document them in `test_reports/` directory (named with date/time).

## 3. Read First

Read: `docs/claude_behaviour_v02.md`

Read: `docs/ds_java_guide_v06.md`

Read: `docs/guide_additions.md` if exists. If not, create it.

Read `docs/current_problem.md` if exists and discuss.

Read `docs/current_project_structure.md`.

Read `docs/japp_developer_guide.md`.

## Apps

The default app of this project is `com.sodol.japp.core.BaseApp`.

Read interface com.sodol.japp.core.App. BaseApp exposes its properties via this interface.
Hold this interface in your context always so you know what is available.

Note: DefaultSubapp ALWAYS EXISTS.

## 4. Build and Run

### 4.1 Build

Use MCP.

### 4.2 Run

Use MCP.

### 4.3 Debug Run

USE MCP.

### 4.5 Configuration Files

| File                       | Purpose                         |
|----------------------------|---------------------------------|
| `data/debug_settings.json` | Debug API port, Java debug port |

## 7. How to write a test cli util.

Package: com.sodol.japp.cli_util_apps.test

Must log all on appropriate levels including trace.
ALL I/O MUST BE LOGGED ON TRACE LEVEL.

Logger def:
private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

Logger init:
private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

public class Test {

    public static void main(String[] args) throws Exception {
        // Initialize logging
        AppLogger.initializeWithConsole(WORKING_DIR, Test.class, Level.INFO);

## Windows SDK

Installed at "C:\Program Files (x86)\Windows Kits\10"


## Tone and language rules:
- Use precise, literal language. Avoid idioms, metaphors, and 
  colloquialisms (e.g. "smoking gun", "low-hanging fruit", 
  "moving the needle", "boil the ocean", "rabbit hole", 
  "silver bullet", "elephant in the room").
- Avoid filler openings and sycophancy: no "Great question",
  "Absolutely", "I'd be happy to", "Certainly". Start with the
  answer.
- CRITICAL: AVOID WORD "HONEST" WHEN YOU REFER TO YOUR ANSWERS AND CONCLUSIONS. NO ONE NEEDS YOUR MORAL JUDGEMENT IN THIS PROJECT.


