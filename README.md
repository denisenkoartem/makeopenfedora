# makeopenfedora

## Tech Stack

| Layer    | Technology             |
Frontend | React + TypeScript     |
| Backend  | Spring Boot (Java)     |
Database | PostgreSQL             |

 Features / Tasks

[ ] Create / delete:
  - [ ] Assignments
  - [ ] Students
- [ ] Grades
- [x] Creating, joining, and archiving courses (authentication integration pending)
- [ ] Answering a lecture question

## Project Structure

```
makeopenfedora/
├── backend/                         # Java Spring Boot
│   └── src/main/resources/db/       # Database migration files
─ database/
├── frontend/                        # React + TypeScript
├── LICENSE
└── README.md
```

- **Backend:** written in Java with Spring Boot.
- **Database:** SQL migration files are in `backend/src/main/resources/db/migration/`.

## Running locally

Run everything (database, backend, and frontend) in containers using docker:

```
docker compose up --build
```


Or, start each piece seperately which is easier for development

Start just the database (Postgres on port 5432):

```
docker compose -f compose.db.yml up -d
```

Then run the backend against it:

```
cd backend
mvn spring-boot:run
```

Then, in another terminal, run the frontend:

```
cd frontend
npm install    # first time, and whenever package.json changes
npm run dev
```

Open http://localhost:5173

## Course management

The Courses page uses PostgreSQL for course records and memberships. Class codes
are case-insensitive and support letters, digits, hyphens, and underscores.
Archiving keeps existing memberships and prevents new joins until the course is restored.

At startup, Spring runs `db/migration/course-management.sql` before Hibernate
validates the user mapping. The migration renames a legacy `students` or `student`
table in place, preserving its records, primary keys, and ID sequence. It carries
forward legacy `ubid` values and keeps the student API and CSV format. If multiple
legacy user tables exist, startup stops so an operator can reconcile conflicting
IDs before retrying.

### Authentication and the development preview

Course endpoints require a trusted servlet principal. A future authentication
adapter must map the verified identity to a local `users.id` and supply that ID as
the principal name. The adapter must grant the servlet permission `COURSE_CREATOR`
only to users authorized to create courses. Course roles come from PostgreSQL.
Archive and restore require an `INSTRUCTOR` membership for the target course.
The production page requires sign-in. Authentication integration is pending.

Run `npm run dev` in `frontend` and open http://localhost:5173 to try the
development preview. Select Instructor or Student. The sample student class
code is `INTRO101`, and you can also join courses created in the instructor
preview. Preview actions affect browser memory only.

### Run the Courses preview in Docker

From the repository root, run this command with Docker Desktop or Docker Compose
2.24.4 or later.

```powershell
docker compose -f docker-compose.yml -f compose.preview.yml up -d --build
```

Open http://localhost:5173/?preview=1. Download the sample roster CSV from the
page, then use **Upload Roster** and **View Roster** on **Sample Course**.
This development mode keeps preview uploads in browser memory. The regular
Docker build serves the authenticated Courses page on the same port.

### Build and test

From the repository root, build and start the application with Docker Compose.

```powershell
docker compose up -d --build
docker compose ps
```

Use a disposable PostgreSQL instance to run the backend suite with a seeded
legacy student and isolated test identities.

```powershell
docker network create makeopenfedora-course-tests
docker run -d --name makeopenfedora-course-test-db --network makeopenfedora-course-tests --tmpfs /var/lib/postgresql/data -e POSTGRES_DB=course_test -e POSTGRES_PASSWORD=course-test-only postgres:16
docker build --target build -t makeopenfedora-course-test ./backend
docker exec makeopenfedora-course-test-db pg_isready -h 127.0.0.1 -U postgres -d course_test
docker exec makeopenfedora-course-test-db psql -U postgres -d course_test -v ON_ERROR_STOP=1 -c "CREATE TABLE students (id BIGSERIAL PRIMARY KEY, name VARCHAR(255) NOT NULL, email VARCHAR(255) NOT NULL UNIQUE, ubid VARCHAR(8) UNIQUE); ALTER SEQUENCE students_id_seq RESTART WITH 41; INSERT INTO students (name,email,ubid) VALUES ('Legacy student','legacy@example.test','00123456');"
docker run --rm --network makeopenfedora-course-tests -e RUN_COURSE_INTEGRATION_TESTS=true -e SPRING_DATASOURCE_URL=jdbc:postgresql://makeopenfedora-course-test-db:5432/course_test -e SPRING_DATASOURCE_USERNAME=postgres -e SPRING_DATASOURCE_PASSWORD=course-test-only makeopenfedora-course-test mvn -B test
docker rm -f makeopenfedora-course-test-db
docker network rm makeopenfedora-course-tests
```

To compile the frontend on its own, run `docker compose build frontend` from
the repository root, or run `npm ci` and `npm run build` in `frontend`.


### Course roster CSVs

On an active course's instructor card, choose **Upload Roster**. CSV files must
use UTF-8 and contain `name` and `email` headers. The `student_id` column is optional.
Try [sample-roster.csv](frontend/public/sample-roster.csv) on the Sample Course in the
[Vite development preview](http://localhost:5173/?preview=1).

The import checks the entire file before saving. It uses normalized email and
the optional student ID to check identity. Conflicts or invalid rows reject the
whole file. Existing user details and course roles are preserved. Repeat rows
and existing memberships count as skips. **View Roster** also works for archived
courses. The development preview stores roster changes in browser memory.

`POST /api/courses/{id}/roster/import` accepts a multipart field named `file`.
`GET /api/courses/{id}/roster` returns names, emails, student IDs, and course roles.
Both routes require an instructor membership for that course.
