# shecancode-attendance-system
SheCanCODE Attendance System is a web-based application designed to manage and automate the process of attendance tracking and transport stipend calculations for SheCanCODE training cohorts. The system provides a secure and auditable way to register students, capture daily attendance, compute weekly transport allowances.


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
