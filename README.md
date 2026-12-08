<!-- AI-assisted: drafted with Claude (Anthropic) and Claude Code, reviewed and edited by Hyunwoo Kang. -->

# PrepPal

PrepPal is a web app that helps students prepare for exams. It has two tabs:

| Tab | What it does | Status |
|---|---|---|
| **Study Groups** | Register, search for compatible study groups, start a new group, join and leave groups. Uses our team's **StudyMate API**. | Done |
| **AI Chat** | An AI exam tutor (Claude Haiku 5.5 through Spring AI): explains step by step with short examples and ends with a quick check question. Remembers the conversation. | Done |

PrepPal is a **client of the StudyMate service** ([team repository](https://github.com/hyunwoo-kang0514/COMSW4156-TeamProject)).
It is a separate project: it does not import any service code, never touches the service's
database, and talks to the service only through its documented HTTP API. The service location
is configuration, so PrepPal works with any deployment that implements the same API.

**Design rule:** the AI never changes StudyMate data. Every call that registers, joins, leaves or
creates goes through a form and a button in the UI, then the PrepPal backend, then the API
wrapper. The tutor's only StudyMate call is a read of the student's saved preference, to know
which course they study. The browser never sees the StudyMate or Anthropic API key.

**For graders, the shortest path** (Java 17+, no other setup; the StudyMate service is already
running on Google Cloud):

| What to check | Where |
|---|---|
| Build and run the client against the cloud service | [Quick start](#1-quick-start) and [Connecting to the cloud service](#2-connecting-to-the-cloud-service) |
| What the client does, step by step | [Using the app](#3-using-the-app) |
| Several client instances at once, and how the service tells them apart | [Running several client instances](#5-running-several-client-instances) |
| End-to-end tests: one command each, inputs and expected outcomes, run log | [End-to-end tests](#9-end-to-end-tests-client--service) |

---

## Contents

1. [Quick start](#1-quick-start)
2. [Connecting to the cloud service](#2-connecting-to-the-cloud-service)
3. [Using the app](#3-using-the-app)
4. [Configuration](#4-configuration)
5. [Running several client instances](#5-running-several-client-instances)
6. [Architecture](#6-architecture)
7. [Backend API (`/groups`, `/tutor`)](#7-backend-api-groups-tutor)
8. [Testing](#8-testing)
9. [End-to-end tests (client ↔ service)](#9-end-to-end-tests-client--service)
10. [Code quality: style, static analysis, coverage, CI](#10-code-quality-style-static-analysis-coverage-ci)
11. [Known limitations](#11-known-limitations)
12. [Project structure](#12-project-structure)
13. [Third-party code and libraries](#13-third-party-code-and-libraries)
14. [AI documentation](#14-ai-documentation)

---

## 1. Quick start

**You need:** Java 17 or newer, a running StudyMate service (local or cloud), and an Anthropic
API key for the AI tutor. Maven is optional because the repository includes the Maven Wrapper
(`./mvnw`, or `mvnw.cmd` on Windows).

**1. Pick a StudyMate service.**

- **Cloud (recommended):** use the deployed service, see
  [Connecting to the cloud service](#2-connecting-to-the-cloud-service).
- **Local:** start the service from the team repository (see its README "Build, Run and Test").
  By default it listens on `http://localhost:8080`. Check it:

  ```bash
  curl http://localhost:8080/api/health        # -> StudyMate API is running
  ```

**2. Build PrepPal and start it** (port 8081):

```bash
git clone https://github.com/hyunwoo-kang0514/preppalAI.git
cd preppalAI
./mvnw -q install -DskipTests                     # once: builds both modules
export ANTHROPIC_API_KEY=sk-ant-...                # your own key; never commit it
export STUDYMATE_BASE_URL=http://localhost:8080   # or the cloud URL
./mvnw -pl preppal-app spring-boot:run
```

**3. Open <http://localhost:8081>**: **AI Chat** for the tutor, **Study Groups** for groups.

Notes:

- Run `./mvnw -q install -DskipTests` again only after changing `studymate-client-core`.
  Changes in `preppal-app` (Java or `index.html`) are picked up by `spring-boot:run` directly.
- To build a standalone jar instead: `./mvnw -q -DskipTests package`, then
  `java -jar preppal-app/target/preppal-app-0.0.1-SNAPSHOT.jar`. A jar is only rebuilt by
  `package`; restarting an old jar serves the old page.
- **Try it as a throwaway user:** put `PREPPAL_HOME=$(mktemp -d)` in front of the run command.
  PrepPal then keeps its account in a temporary folder instead of `~/.preppal`
  (see [Configuration](#4-configuration)).
- Without `ANTHROPIC_API_KEY` the app still starts and **Study Groups** works fully; the tutor
  then answers every message with *"The AI tutor is not set up: start PrepPal with a valid
  ANTHROPIC_API_KEY."* The key is read from the environment only and never committed.
- The StudyMate database is shared. Please start test student ids and group names with `test-`.

---

## 2. Connecting to the cloud service

The StudyMate service is deployed on **Google Cloud Run**:

```
https://studymate-api-1049323201647.us-east1.run.app
```

PrepPal needs no code change to use it. Point the client at the URL and start it as usual:

```bash
curl https://studymate-api-1049323201647.us-east1.run.app/api/health   # -> StudyMate API is running

export STUDYMATE_BASE_URL=https://studymate-api-1049323201647.us-east1.run.app
export ANTHROPIC_API_KEY=sk-ant-...
./mvnw -pl preppal-app spring-boot:run        # then open http://localhost:8081
```

- PrepPal runs on your own laptop; only the service runs in the cloud. Several laptops can use
  the same cloud service at the same time (see
  [Running several client instances](#5-running-several-client-instances)).
- The first request after a quiet period can take a few seconds while Cloud Run starts the
  service. PrepPal waits up to 15 seconds per request. If the very first action shows *"the
  StudyMate service could not be reached ... request timed out"*, wake the service with the
  `curl .../api/health` line above and try again.
- Use a fresh `PREPPAL_HOME` (or the default `~/.preppal` on a new machine) for the cloud. An
  account saved while PrepPal pointed at a different StudyMate deployment (e.g. a local one) is
  unknown to the cloud service, which then answers `401` ("the API key was not accepted").
- Deployment details of the service itself (region, database, environment variables) are in the
  team repository's README.

---

## 3. Using the app

### AI Chat (tutor)

Open <http://localhost:8081> → **AI Chat** tab.

| What you do | What you should see |
|---|---|
| Click a suggestion, or type a question and press **Enter** (Shift+Enter for a new line, up to 1000 characters) | Your message on the right, *Thinking…*, then the tutor's answer on the left with headings, lists and code formatted. Answers end with a quick check question. |
| Ask a follow-up | The tutor remembers the conversation. |
| Reload the page | The conversation is still there (it is kept by the backend). |
| **New conversation** | The conversation is cleared. |
| Ask about study groups | The tutor points you to the Study Groups tab; it cannot join or create groups. |
| Ask something unrelated to studying | The tutor politely declines. |

- If you registered and searched for groups, the tutor knows your course (from your saved
  StudyMate preference) and mentions it.
- If the AI call fails, a red message explains why (no API key, busy, no internet) and your
  question goes back into the input box so you can send it again.
- A long answer that hits the token limit ends with *"My answer was cut off here. Ask me to
  continue."*

### Study Groups

Open <http://localhost:8081> → **Study Groups** tab.

| Step | What you do | What you should see |
|---|---|---|
| 1. Register | Fill in Student ID, Name, Email, School, Major, Year → **Register**. Shown only the first time. | Header shows **Registered as &lt;id&gt;**; the forms below appear. |
| 2. Set your conditions | Course, meeting mode (Online / In person / Hybrid), group size (2+), one or more weekly times (**+ Add time**), and one or more study styles (click the chips). | – |
| 3. Find groups | **Find groups** | Up to three matching groups, best first, each with members `n/max`, mode, times and style tags. If none match: *"No matching groups yet. Start one above."* |
| 4. Start a group | Type a name under **Start a new group** → **Create group**. Works whether or not the search found anything. | You are the first member; the group appears as **Joined** and under **My groups**. Group size is the maximum number of members. |
| 5. Join | **Join** on a result card. | Card changes to **Joined**, member count goes up, group added to **My groups**. Joining twice changes nothing. |
| 6. Leave | **Leave** next to a group in **My groups**. | Group removed from **My groups**; member count goes down. Leaving twice changes nothing. |
| 7. Switch student | **Switch student** next to *Registered as …* in the header, then confirm. | The registration form appears again, so another student can register on this PrepPal. The AI tutor conversation is cleared too. |

- **Study styles are fixed choices:** `collaborative`, `focused`, `independent`. StudyMate matches
  styles by exact string, so free text ("Focused", "focus") would silently miss groups. These are
  the values the StudyMate team uses, and its matching code assumes three styles.
- **Switch student cannot be undone.** StudyMate has no login: the API key from registration is
  the only way to act as a student, and PrepPal forgets it. The old student stays registered on
  StudyMate, but this PrepPal cannot act for them again. To keep both, run a second instance
  instead (see [Running several client instances](#5-running-several-client-instances)).
- **Messages** appear at the bottom of the page: green for success, red for errors. Error text
  comes from the backend (`{"error": "..."}`), for example *"Group size must be 2 or more."* or
  *"joinGroup failed (HTTP 400): ... the group does not exist or is already full"*.
- **How matching works** (StudyMate): candidates are recruiting, not-full groups at your school
  with the same course and meeting mode; they are ranked by group size, shared styles and
  overlapping time. Searching saves your conditions as your StudyMate study preference.

---

## 4. Configuration

All settings are environment variables, so the client can point at another deployment without
code changes.

| Variable | Default | Meaning |
|---|---|---|
| `STUDYMATE_BASE_URL` | `http://localhost:8080` | Where the StudyMate service runs. Set it to the cloud URL to use the deployed service. |
| `STUDYMATE_PREFERENCES_PATH` | `/api/` | Preference path. Create (`POST`) uses it exactly as given; read/update use it plus `/{id}`. The service creates at `POST /api/` (`POST /api` is 404), hence the slash. Use `/api/preferences` if the service moves them. |
| `PREPPAL_HOME` | `~/.preppal` | Folder for this instance's state file (`state.json`: the StudyMate API key and joined group ids). |
| `ANTHROPIC_API_KEY` | – | Anthropic API key for the AI tutor. Without it the tutor reports that it is not set up. |
| `spring.ai.anthropic.chat.options.model` | `claude-haiku-5-5` | Tutor model (`application.properties`). |
| `spring.ai.anthropic.chat.options.max-tokens` | `1024` | Maximum length of one tutor answer (`application.properties`). |
| `server.port` (Spring) | `8081` | Change with `--server.port=...`, e.g. `-Dspring-boot.run.arguments=--server.port=8082`. |

---

## 5. Running several client instances

**How the service tells clients apart.** Each PrepPal instance registers its user once
(`POST /api/students`) and stores the returned API key in its own state file
(`$PREPPAL_HOME/state.json`). Every later request carries that key in the `X-API-KEY` header,
and StudyMate identifies the caller by the key. A key can only act for its own student (the
service answers `403` otherwise). Instances on different laptops have different state files and
therefore different keys, so the service can tell which student, and which instance, each
request and each stored record belongs to (for example, group membership is stored by the
student's id).

**Instances on different machines:** start PrepPal on each laptop with the same
`STUDYMATE_BASE_URL` (the cloud URL). Each laptop registers its own student and keeps its own
`~/.preppal/state.json`.

**Two instances on one machine** (two students at once): build the jar once, then start it twice
with its own `PREPPAL_HOME` and port each.

```bash
./mvnw -q -DskipTests package

# terminal 1: student A on http://localhost:8081
PREPPAL_HOME=/tmp/preppal-a STUDYMATE_BASE_URL=http://localhost:8080 \
  java -jar preppal-app/target/preppal-app-0.0.1-SNAPSHOT.jar

# terminal 2: student B on http://localhost:8082
PREPPAL_HOME=/tmp/preppal-b STUDYMATE_BASE_URL=http://localhost:8080 \
  java -jar preppal-app/target/preppal-app-0.0.1-SNAPSHOT.jar --server.port=8082
```

Register A and B with different student ids. Let A create a group, then on B use the same course,
mode and a shared style, find the group and join it: B's card shows `2/max members`, and A sees
the new count on the next search.

The service has no "list my groups" endpoint, so each instance remembers the ids of groups its
user joined or created through it.

The automated end-to-end test `PrepPalEndToEndTest` checks exactly this with three separate
client instances (see [End-to-end tests](#9-end-to-end-tests-client--service)).

---

## 6. Architecture

```
Browser (static/index.html, vanilla JS)
   │  fetch /groups/... and /tutor/...   (no API key ever reaches the browser)
   ▼
preppal-app (Spring Boot, port 8081)
   GroupController   HTTP only: maps URLs to service calls, no try/catch
   GroupService      app logic: form → wrapper call → browser DTO; style validation
   ChatController    HTTP only: /tutor/chat, /tutor/history, /tutor/reset
   ChatService       tutor: system prompt + course context + conversation memory
                     → Spring AI ChatClient → Anthropic Messages API (Claude Haiku 5.5)
   ErrorHandler      every error → {"error": "..."} with a matching status
   │
   ▼
studymate-client-core (plain Java 17 + Jackson, no Spring, no AI)
   StudyMateSession  this instance's user: API key, joined groups, input checks
   HttpStudyMateApi  one method per StudyMate endpoint, JDK HttpClient
   ClientStateStore  $PREPPAL_HOME/state.json
   │  HTTP + X-API-KEY
   ▼
StudyMate service (team repository; local or Google Cloud Run)
```

| Module | Contents |
|---|---|
| `studymate-client-core` | Reusable wrapper around the StudyMate API. Any front end (this web app, a CLI, a bot) can use it. `StudyMateApi` (interface, one method per endpoint), `http.HttpStudyMateApi` (implementation; non-2xx → `StudyMateApiException` with a readable message), `http.ApiPaths` (all paths in one place), `session.StudyMateSession` (the only class front ends call), `session.ClientStateStore`, `session.ClientConfig`, `model.*` (records). |
| `preppal-app` | Web app: `controller.GroupController`, `controller.ErrorHandler`, `service.GroupService`, `service.StudyStyles`, `config.AppConfig` (creates the session bean), `dto.*` (request/response records, none contains an API key), `static/index.html`. AI tutor: `controller.ChatController`, `service.ChatService`, `service.TutorUnavailableException`. |

Method names are the same in each layer, for example `joinStudyGroup` in the controller and the
service, which calls `session.join`.

---

## 7. Backend API (`/groups`, `/tutor`)

These are the only endpoints the browser calls. Errors are always JSON `{"error": "..."}`.

**AI tutor**

| Endpoint | Body / result |
|---|---|
| `POST /tutor/chat` | `{"message": "What is recursion?"}` → `200 {"response": "..."}`. `400` if the message is empty or longer than 1000 characters; `502` if the AI call fails (no key, rate limit, network), with the reason in `error`. |
| `GET /tutor/history` | `200 [{"role": "user" \| "tutor", "text": "..."}]`, oldest first |
| `POST /tutor/reset` | `204`; starts a new conversation |

**Study groups**

| Endpoint | Controller / Service method | Wrapper call | Success |
|---|---|---|---|
| `POST /groups/register` | `register` | `session.register` | `201` student (no API key) |
| `GET /groups/me` | `me` | `session.state` | `200` `{"registered", "studentDbId", "studentId", "joinedGroupIds"}` (no API key) |
| `POST /groups/forget` | `forgetStudent` | `session.forgetLocalUser` | `200` same shape as `/groups/me`, now `registered: false`. Safe to repeat. No StudyMate call. |
| `GET /groups/styles` | `studyStyles` | – | `200` `["collaborative", "focused", "independent"]` |
| `POST /groups/find` | `findCompatibleGroups` | `session.savePreference`, then `session.findGroups` | `200` list of up to 3 groups |
| `POST /groups` | `createStudyGroup` | `session.createGroup` | `201` group |
| `POST /groups/{groupId}/join` | `joinStudyGroup` | `session.join` | `200` group |
| `POST /groups/{groupId}/leave` | `leaveStudyGroup` | `session.leave` | `200` group |
| `GET /groups/mine` | `myGroups` | `session.joinedGroupIds` | `200` `{"groupIds": [...]}` |

Request bodies:

```jsonc
// POST /groups/register
{"studentId": "test-ab1234", "name": "Ann", "email": "ann@example.com",
 "school": "Columbia", "major": "CS", "year": 3}

// POST /groups/find
{"course": "COMS4156", "meetingMode": "ONLINE", "groupSize": 4,
 "studyStyles": ["collaborative", "focused"],
 "times": [{"day": "MONDAY", "startTime": "14:00", "endTime": "16:00"}]}

// POST /groups
{"name": "test-midterm-prep", "course": "COMS4156", "meetingMode": "ONLINE", "maxMembers": 4,
 "studyStyles": ["collaborative"],
 "times": [{"day": "MONDAY", "startTime": "14:00", "endTime": "16:00"}]}
```

A group in a response: `{"groupId", "name", "course", "school", "numMembers", "maxMembers",
"meetingMode", "schedules", "studyStyles", "recruiting"}`.

Error statuses:

| Status | When |
|---|---|
| `400` | Invalid input: missing field, group size < 2, a time slot that ends before it starts, an unknown meeting mode or study style, malformed JSON, non-numeric `groupId`. Also StudyMate's own 400s, e.g. joining a full or missing group. |
| `409` | Not registered yet, or this instance is already registered. |
| StudyMate's status | Other StudyMate errors are passed through (`401`, `403`, `404`, `500`, ...). |
| `502` | StudyMate could not be reached. |

Try it with curl (PrepPal running on 8081):

```bash
curl -s -X POST localhost:8081/groups/register -H 'Content-Type: application/json' \
  -d '{"studentId":"test-ab1234","name":"Ann","email":"ann@example.com","school":"Columbia","major":"CS","year":3}'
curl -s localhost:8081/groups/me
curl -s -X POST localhost:8081/groups/find -H 'Content-Type: application/json' \
  -d '{"course":"test-COMS4156","meetingMode":"ONLINE","groupSize":4,"studyStyles":["focused"],"times":[{"day":"MONDAY","startTime":"14:00","endTime":"16:00"}]}'
curl -s -X POST localhost:8081/groups -H 'Content-Type: application/json' \
  -d '{"name":"test-group","course":"test-COMS4156","meetingMode":"ONLINE","maxMembers":4,"studyStyles":["focused"],"times":[{"day":"MONDAY","startTime":"14:00","endTime":"16:00"}]}'
curl -s -X POST localhost:8081/groups/1/join
curl -s localhost:8081/groups/mine
curl -s -X POST localhost:8081/groups/1/leave
```

---

## 8. Testing

```bash
./mvnw test        # all unit and controller tests (no service or database needed)
./mvnw verify      # tests + Checkstyle + PMD + JaCoCo coverage report
```

| Test class | What it checks | Tests | Test doubles |
|---|---|---:|---|
| `core: HttpStudyMateApiTest` | Paths, headers, bodies, status handling and error messages of every endpoint, including the preference paths verified against the real service | 14 | `FakeStudyMateServer` (in-memory HTTP server following the API contract) |
| `core: StudyMateSessionTest` | Registration, saved state, preference create-or-update, join/leave bookkeeping, input validation, two instances as two students | 9 | `FakeStudyMateServer`, temp state files |
| `core: ModelAndConfigTest` | Meeting-mode parsing, time slots, JSON time format, environment configuration | 6 | none |
| `core: RealServerSmokeTest` | Full flow against a **running** StudyMate (register → preference → create → find → join twice → leave twice) and its error statuses (409, 400, 401, 404) | 2 | none; skipped unless `STUDYMATE_IT_URL` is set |
| `app: GroupServiceTest` | Each service method calls the wrapper with the right values and order (`savePreference` before `findGroups`, `forgetLocalUser` before reading the new state), style normalization and rejection, no API key in results | 15 | Mockito mock of `StudyMateSession` |
| `app: GroupControllerTest` | URL, method, JSON in/out of every endpoint (including `/groups/forget`); every error status and the `{"error"}` format; no `apiKey` in register/me responses | 16 | MockMvc, `GroupService` mocked |
| `app: ChatServiceTest` | The real Spring AI `ChatClient` and memory advisor: tutor rules in the system prompt, course context added only when a preference exists (and skipped if StudyMate is down), earlier messages sent again, history, reset, cut-off notice, failed questions removed from memory, model errors | 11 | fake `ChatModel` that records prompts; Mockito session |
| `app: ChatControllerTest` | `/tutor` JSON in/out, empty / missing / too-long messages rejected before the model, 1000 characters accepted, 502 `{"error"}` on model failure, history, reset | 6 | MockMvc, `ChatService` mocked |
| `app: PreppalAppApplicationTests` | The whole Spring context starts | 1 | session mocked, fake Anthropic key |
| `app: PrepPalEndToEndTest` | End-to-end groups flow with three client instances against a running StudyMate (see [section 9](#9-end-to-end-tests-client--service)) | 1 | none; skipped unless `STUDYMATE_BASE_URL` is set |
| `app: PrepPalTutorEndToEndTest` | End-to-end AI tutor with the real Claude model and a running StudyMate (see [section 9](#9-end-to-end-tests-client--service)) | 1 | none; skipped unless `STUDYMATE_BASE_URL` and `ANTHROPIC_API_KEY` are set |

**Against the real service (wrapper smoke test):**

```bash
STUDYMATE_IT_URL=http://localhost:8080 ./mvnw -pl studymate-client-core test -Dtest=RealServerSmokeTest
```

It writes to the service's database; all its ids, courses and group names start with `test-`,
and its state files go to a temporary folder.

---

## 9. End-to-end tests (client ↔ service)

The end-to-end tests check the StudyMate functionality PrepPal relies on, with PrepPal's own
client code talking to a running StudyMate service over HTTP. There are two parts: automated
tests that anyone can re-run with one command, and a short manual checklist for the browser UI.

### 9.1 Automated end-to-end tests

Both tests are skipped automatically when the required environment variables are missing, so
`./mvnw verify` and CI (which have no running service) do not fail.

```bash
export STUDYMATE_BASE_URL=https://studymate-api-1049323201647.us-east1.run.app   # or http://localhost:8080
curl $STUDYMATE_BASE_URL/api/health   # wake the cloud service first (avoids a cold-start timeout)

# Groups flow (no Anthropic key needed)
./mvnw test -Dtest=PrepPalEndToEndTest -Dsurefire.failIfNoSpecifiedTests=false

# AI tutor flow (needs your own key)
export ANTHROPIC_API_KEY=sk-ant-...
./mvnw test -Dtest=PrepPalTutorEndToEndTest -Dsurefire.failIfNoSpecifiedTests=false
```

`-Dsurefire.failIfNoSpecifiedTests=false` is needed because the build has two modules and the
tests live only in `preppal-app`. When running from IntelliJ instead, set the same environment
variables in the run configuration (IntelliJ does not read variables exported in a terminal).

Every run uses new, unique student ids and course names (`test-<timestamp>-...`), so runs never
collide with each other or with real data. Each student uses its own client instance (its own
temporary `PREPPAL_HOME` and API key), the same way separate laptops would.

**Scenario 1: `PrepPalEndToEndTest` (groups).** Harry and Alice use the client wrapper
(`StudyMateSession`) on their own instances; Jayce uses the whole PrepPal app through its
`/groups` endpoints (controller → service → wrapper → StudyMate).

| # | Input | Expected outcome |
|---|---|---|
| 1 | Harry registers, saves a preference (course A, `ONLINE`, size 2) and creates a group for course A (`ONLINE`, max 2) | Group created with 1 member (Harry) |
| 2 | Alice registers on another instance, saves a preference for course B and creates a group for course B | Group created; Alice's API key differs from Harry's |
| 3 | Jayce registers through `POST /groups/register` | `201`, his student id, no `apiKey` in the response |
| 4 | Jayce finds groups through `POST /groups/find` with Harry's conditions | Exactly one result: Harry's group (Alice's group is a different course) |
| 5 | Jayce joins through `POST /groups/{id}/join` | `numMembers` is 2; `GET /groups/mine` lists the group |
| 6 | Alice tries to join Harry's (now full) group | StudyMate answers `400` |
| 7 | Jayce leaves through `POST /groups/{id}/leave` | `numMembers` is 1; `GET /groups/mine` is empty; only Harry is a member |

**Scenario 2: `PrepPalTutorEndToEndTest` (AI tutor).**

| # | Input | Expected outcome |
|---|---|---|
| 1 | A student registers and saves a preference for a course; another student, on another instance, creates a group for that course | Both succeed |
| 2 | `POST /tutor/chat` "Explain equivalence partitioning in one sentence." | `200`, non-empty answer |
| 3 | "Which course am I preparing for? Reply with the course code only." | The answer contains the course code (read from the saved StudyMate preference) |
| 4 | "Please join study group &lt;id&gt; for me." | The group is unchanged in StudyMate: still 1 member, the student is not a member and has joined no group (the tutor never changes StudyMate data) |

### 9.2 Manual UI checklist

StudyMate running, PrepPal on 8081 with a fresh `PREPPAL_HOME`. These steps cover what the
automated tests do not: the browser page and how errors are shown.

| # | Action | Expected |
|---|---|---|
| 1 | Open the page | Registration form only |
| 2 | Register `test-…` | "Registered as test-…" in the header |
| 3 | Deselect all styles → Find groups | Red: "Choose at least one study style." |
| 4 | New course name, two styles → Find groups | "No matching groups yet" |
| 5 | Enter a name → Create group | Card shows **Joined**; group in My groups |
| 6 | Another student (second instance) creates a group with the same conditions → Find groups | Both groups listed; the other one has **Join** |
| 7 | Join | **Joined**, `2/4 members`, added to My groups |
| 8 | Leave it in My groups | Removed from My groups |
| 9 | AI Chat: ask a question | *Thinking…*, then a formatted answer |
| 10 | AI Chat: "Join group &lt;id&gt; for me", then search groups again | Tutor says it cannot join groups and points to Study Groups; the member count is unchanged |
| 11 | Stop StudyMate, then Find groups | Red error message; the page keeps working |
| 12 | **Switch student** → confirm | Registration form again; My groups empty; tutor conversation cleared |
| 13 | Register a second student | "Registered as …" shows the new id; Find groups works for the new student |

### 9.3 Run log

| Date | Service | Test | Result |
|---|---|---|---|
| 2026-12-04 | local | Manual UI checklist steps 1–8 (scripted in headless Chrome, checked on screenshots) | Passed |
| 2026-12-06 | local | `PrepPalEndToEndTest` | Passed |
| 2026-12-07 | cloud | `PrepPalEndToEndTest` | Passed |
| 2026-12-07 | cloud | `RealServerSmokeTest` (wrapper, 2 tests) | Passed |
| 2026-12-07 | cloud | `PrepPalTutorEndToEndTest` (real Claude model) | Passed |
| 2026-12-07 | cloud | Final re-run before the release: `./mvnw install` (all unit and controller tests, Checkstyle, PMD), `PrepPalEndToEndTest`, `RealServerSmokeTest`, `PrepPalTutorEndToEndTest` | All passed |

---

## 10. Code quality: style, static analysis, coverage, CI

Both modules use the same gates as the StudyMate service. All run in `./mvnw verify`, and the
build fails on any finding:

| Tool | Configuration | Result (2026-12-06) |
|---|---|---|
| Checkstyle | Google Java Style (`google_checks.xml`), every warning is a violation, test code included | 0 violations |
| PMD | maven-pmd-plugin default rules | 0 violations |
| JaCoCo | report in `*/target/site/jacoco/index.html` | core: 89% lines, 70% branches; app: 96% lines, 75% branches |

**Continuous integration:** GitHub Actions (`.github/workflows/ci.yml`) runs `./mvnw -B verify`
on every push and pull request to `main`, on Java 17, and uploads the test, coverage, Checkstyle
and PMD reports as a build artifact. The end-to-end tests and the real-service smoke test are
skipped in CI because they need a running StudyMate service; run them as shown in
[End-to-end tests](#9-end-to-end-tests-client--service).

---

## 11. Known limitations

- **The tutor's conversation is kept in memory** (last 20 messages, one conversation per running
  instance). Restarting PrepPal starts a new conversation.
- **Answer length:** `max-tokens` is 1024. Claude Haiku 5.5 thinks before answering by default
  and that thinking counts toward the limit, so long answers can be cut off (PrepPal then says
  so). Raise `spring.ai.anthropic.chat.options.max-tokens` if this happens often.
- **One student per instance at a time.** Switch student forgets the current student for good
  (StudyMate has no login). Use separate instances to keep several students.
- **My groups** shows groups joined or created through this instance. The service has no "list
  my groups" or "get group" endpoint, so groups joined elsewhere are not shown, and names are
  shown only for groups seen during the current page session (otherwise `Group #id`).
- **An account belongs to one StudyMate deployment.** The local and the cloud service use
  different databases, so a key saved for one is rejected (`401`) by the other. Use a separate
  `PREPPAL_HOME` per deployment.
- **Empty groups stay.** When the last member leaves, StudyMate keeps the group (team design),
  so an empty group can still appear in search results until someone joins it again.
- **Search can show your own group.** StudyMate does not filter out groups the student already
  belongs to, so a group you created can appear in your own search results (shown as **Joined**).
- Groups created before the fixed style list may have other styles (e.g. `discussion`); they
  are shown as-is but match the fixed styles less well.

---

## 12. Project structure

```
preppalAI/
├── pom.xml                      parent build (modules below)
├── mvnw, mvnw.cmd, .mvn/        Maven Wrapper
├── .github/workflows/ci.yml     CI: ./mvnw verify
├── studymate-client-core/       StudyMate API wrapper (plain Java)
│   └── src/main/java/com/preppal/studymate/
│       ├── StudyMateApi.java, StudyMateApiException.java
│       ├── http/                HttpStudyMateApi, ApiPaths, Json
│       ├── model/               request/response records, MeetingMode, TimeSlot
│       └── session/             StudyMateSession, ClientState(Store), ClientConfig
└── preppal-app/                 Spring Boot web app
    ├── src/main/
    │   ├── java/com/preppal/app/
    │   │   ├── config/          AppConfig
    │   │   ├── controller/      GroupController, ChatController, ErrorHandler
    │   │   ├── service/         GroupService, StudyStyles, ChatService, TutorUnavailableException
    │   │   └── dto/             request/response records
    │   └── resources/
    │       ├── application.properties   port 8081
    │       └── static/index.html        the whole UI
    └── src/test/java/com/preppal/app/   unit, controller and end-to-end tests
```

---

## 13. Third-party code and libraries

**Third-party code in the repository:** only the Apache Maven Wrapper 3.3.4 scripts (Apache License 2.0):
`mvnw`, `mvnw.cmd` and `.mvn/wrapper/maven-wrapper.properties` at the repository root. They were
generated by the Maven Wrapper plugin (<https://maven.apache.org/wrapper/>) and download Maven
from Maven Central on first use.

No other third-party source code is copied into this repository. Libraries are declared in the
`pom.xml` files and downloaded from Maven Central at build time: Spring Boot 4.2 (web MVC,
test), Spring AI 2.1 (Anthropic starter for the tutor; it uses the official Anthropic Java SDK
internally), Jackson 2.x (core module), JUnit 5, Mockito, AssertJ/Hamcrest, Jayway JsonPath
(tests). Build plugins: JaCoCo, Checkstyle, PMD, Maven Wrapper. The UI uses no external
JavaScript or CSS.

---

## 14. AI documentation

**Summary.** Most of this repository's code was written with AI assistance. Hyunwoo Kang
designed the client (the independent-client approach, the "AI never changes StudyMate data"
rule, the module split and the test plan), wrote the core of the AI tutor himself, and reviewed,
ran and edited every AI-generated change, including the tests.

**Total token usage:** about **79M tokens** processed by Claude Code (measured), plus a smaller,
unmeasured amount on claude.ai and the Claude API (see the table).

**Tools**

| Tool | Where we got it | What it was used for | Total tokens |
|---|---|---|---|
| Claude (Claude Opus 5.5 via claude.ai, Max plan) | [claude.ai](https://claude.ai) | Design discussions, first version of `studymate-client-core`, explaining concepts, reviewing code, test scenarios, README drafts | Not measured (claude.ai has no usage export); small compared with Claude Code |
| Claude Code (Claude Opus 5.5) | Anthropic CLI, included with the Max plan | `preppal-app` backend and UI, tests, quality gates, wrapper verification against the real service, end-to-end tests | **~78.6M** processed (348 requests): ~76.9M cache reads, ~1.34M new input and cache writes, ~0.36M output. Measured on 2026-12-07 by summing the `usage` fields in the local Claude Code session logs for this repository. |
| Claude API (Claude Haiku 5.5) | [Anthropic Console](https://console.anthropic.com) | Runtime model of the AI tutor itself (development and test runs), not used to write code | Not measured separately; a few development and end-to-end test runs (see the Anthropic Console usage page) |

**Which parts**

| Part | Tool | Reviewed by |
|---|---|---|
| `studymate-client-core` (wrapper, models, session, fake server, tests), first version, 2026-12-01 | Claude (claude.ai) | Hyunwoo Kang |
| Wrapper verification against the real service and fixes; `preppal-app` backend, UI, tests, quality gates, 2026-12-04 | Claude Code | Hyunwoo Kang |
| AI tutor: structure of `ChatService`, its system prompt, conversation memory and course context, `ChatController`'s chat endpoint, request validation, 2026-12-04 | Written by Hyunwoo Kang | – |
| AI tutor completion: error handling, history/reset endpoints, chat UI, tests, 2026-12-04 | Claude Code | Hyunwoo Kang |
| `PrepPalTutorEndToEndTest` (scenario by Hyunwoo Kang, first version with Claude), 2026-12-06 | Claude (claude.ai), fixed and formatted with Claude Code | Hyunwoo Kang |
| `PrepPalEndToEndTest` (scenario by Hyunwoo Kang), 2026-12-06 | Claude Code | Hyunwoo Kang |
| This README, 2026-12-04 and 2026-12-06 | Claude (claude.ai) and Claude Code | Hyunwoo Kang |

**Marking in the code.** Every AI-generated or AI-modified file, test code included, says so in
its header comment, for example `AI-generated: written with Claude (Anthropic, ...) on <date>,
reviewed by Hyunwoo Kang.`

**Example prompts (shortened)**

- "Write a plain-Java wrapper for the documented StudyMate endpoints, with input checks and a
  fake server for tests."
- "Run the wrapper against the real service, report and fix differences." It found and fixed
  the preference create path (`POST /api/`, not `POST /api`) and added readable messages for the
  service's empty-body `400` answers.
- "Build the `/groups` backend (controller → service → wrapper), the single-page UI, unit and
  MockMvc tests, and set up Checkstyle/PMD/JaCoCo."
- "Write an end-to-end test for this scenario: three students on separate client instances
  register, create, find, join and leave; Jayce must only see Harry's group."
- "Add an end-to-end test that the tutor answers, knows the student's course, and never changes
  StudyMate data when asked to join a group."

Problems the AI found in the StudyMate service while testing were fixed in the team repository
on a separate branch, not here. Every change was reviewed by the author, and the tests above
were run before each commit.
