# TypeRace — Multiplayer Typing Arena (`springexam`)

A real-time multiplayer typing competition platform built with **Spring Boot**, **WebSocket/STOMP**, **Spring Data JPA**, and **MySQL** (with an H2 profile for quick testing).

## Running the Application

### 1. With MySQL (default)
Ensure MySQL is running on `localhost:3306` (configured in `src/main/resources/application.properties` with `root` / empty password; update `spring.datasource.password` if needed). The `typerace` database is created automatically.

```bash
mvn spring-boot:run
```

### 2. With H2 In-Memory Database (no MySQL required)
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

Open **http://localhost:8080** in two browser windows to race!

## Running Tests
```bash
mvn test
```
