# makeopenfedora

## Tech Stack

| Layer    | Technology             |
Frontend | React + TypeScript     |
| Backend  | Spring Boot (Java)     |
Database | PostgreSQL             |

 Features / Tasks

[ ] Create / delete:
  - [ ] Courses
  - [ ] Assignments
  - [ ] Students
- [ ] Grades
- [ ] Joining a course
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
- **Database:** SQL migration files are in `backend/src/main/resources/db/` (e.g. `V1__create_student_table.sql`).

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

