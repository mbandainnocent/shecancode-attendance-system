# shecancode-attendance-system
SheCanCODE Attendance System is a web-based application designed to manage and automate the process of attendance tracking and transport stipend calculations for SheCanCODE training cohorts. The system provides a secure and auditable way to register students, capture daily attendance, compute weekly transport allowances.

## Trainer cohort access

An admin invites trainers with `POST /api/v1/trainers`, creates a cohort, then assigns an existing trainer using `POST /api/v1/cohort/{cohortId}/trainers` with `{"trainerId":"<user UUID>"}`. Get the trainer UUID from the admin user list (`GET /api/v1/users?role=TRAINER`). `GET /api/v1/cohort/{cohortId}/trainers` lists assignments; `DELETE /api/v1/cohort/{cohortId}/trainers/{trainerId}` revokes access. All assignment endpoints are ADMIN-only.

An authenticated student can view the trainers assigned to their cohort with `GET /api/v1/students/me/mentors`. This STUDENT-only endpoint returns the same trainer details as the cohort assignment list, or an empty list if no cohort or mentor is assigned.

An authenticated student can view their estimated daily stipend with `GET /api/v1/students/me/stipend/daily`. The response shows the cohort's monthly stipend divided by the student's group class sessions recorded this month through today. The daily estimate can change as more sessions are added; before the first session, `dailyAmount` is `null` and `classDays` is `0`.

Trainers see only assigned cohorts. Cohort-specific requests are checked against the assignment, and trainer searches and program attendance reports must specify an assigned cohort. Existing trainers have no cohort access until an admin assigns them. Hibernate creates the assignment table on startup; production databases can also apply `src/main/resources/db/manual-migrations/003_trainer_cohort_assignments.sql`.


## Shared Kafka for attendance and stipend

This stack owns Kafka (`shecancode-kafka:29092` inside Docker,
`localhost:9092` from the host) and the named `shecancode-network` network.
From the workspace root, start the broker before stipend:

```sh
docker compose -f shecancode-attendance-system/docker-compose.yaml up -d --wait kafka
docker compose -f stipend-service/Stipend-Service/docker-compose.yaml up -d --build --wait --wait-timeout 300
```

Both services use `student-registration-events` for registrations and
`attendance-events` for attendance. Stipend keeps its own PostgreSQL database.
Stop stipend before taking down this stack because it uses this stack's network.
These changes align connectivity and topic names; event payload, status,
versioning, and deserialization compatibility still need to be addressed before
end-to-end stipend processing works.
