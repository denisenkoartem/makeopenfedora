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
keopenfedora/
├── backend/                         # Java Spring Boot
│   └── src/main/resources/db/       # Database migration files
─ database/
├── frontend/                        # React + TypeScript
├── LICENSE
└── README.md
```

- **Backend:** written in Java with Spring Boot.
- **Database:** SQL migration files are in `backend/src/main/resources/db/` (e.g. `V1__create_student_table.sql`).


//From Stack overflow

To build a dockerfile, go:

docker build -t makeopenfedora-backend ./backend

To run, go 

docker start coursesdb
docker run --rm -p 8080:8080 \
  --add-host=host.docker.internal:host-gateway \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/courses \
  makeopenfedora-backend

