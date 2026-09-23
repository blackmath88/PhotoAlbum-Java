# Photo Album Application

A Java 25 and Spring Boot 4 photo gallery that stores image data and metadata in
PostgreSQL. It supports upload, gallery browsing, detail navigation, and deletion.

## Technology

- Java 25
- Spring Boot 4.0
- Spring Data JPA and PostgreSQL
- Thymeleaf and Bootstrap
- Maven
- Docker and Docker Compose

## Run locally with Docker

1. Create the local environment file:

   ```bash
   cp .env.example .env
   ```

2. Replace the placeholder passwords in `.env`.

3. Start PostgreSQL and the application:

   ```bash
   docker compose up --build
   ```

4. Open <http://localhost:8080>.

Docker Compose starts PostgreSQL on port `5432` and the application on port
`8080`. Hibernate creates or updates the `photos` table automatically. Photo
content is stored in PostgreSQL as `bytea`; no persistent application filesystem
is required.

## Run locally without Docker

Provide a PostgreSQL database and set:

```bash
export SPRING_PROFILES_ACTIVE=docker
export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/photoalbum"
export SPRING_DATASOURCE_USERNAME="photoalbum"
export SPRING_DATASOURCE_PASSWORD="<password>"
export APP_ADMIN_PASSWORD="<strong-password>"
mvn spring-boot:run
```

The `docker` profile uses password authentication for local development only.

## Azure Database for PostgreSQL

The default profile uses passwordless authentication with an Azure managed
identity. Configure these environment variables in the Azure compute resource:

```text
POSTGRESQL_SERVER=<server-name-without-domain>
POSTGRESQL_PORT=5432
POSTGRESQL_DATABASE=photoalbum
MANAGED_IDENTITY_NAME=<managed-identity-database-principal>
MANAGED_IDENTITY_CLIENT_ID=<client-id-for-a-user-assigned-identity>
APP_ADMIN_PASSWORD=<strong-application-admin-password>
```

Omit `MANAGED_IDENTITY_CLIENT_ID` when using a system-assigned identity. The
identity must exist as a PostgreSQL principal and have permission to connect to
the database and create or update the application schema.

## Build and test

```bash
mvn clean test
mvn package
```

## Database schema

The `photos` table uses lowercase PostgreSQL identifiers:

- `id` — `varchar(36)` primary key
- `original_file_name` — `varchar(255)`
- `photo_data` — `bytea`
- `stored_file_name` — `varchar(255)`
- `file_path` — `varchar(500)`
- `file_size` — `bigint`
- `mime_type` — `varchar(50)`
- `uploaded_at` — `timestamp`
- `width`, `height` — integer

The application generates UUID identifiers in Java and uses PostgreSQL-native
date extraction, pagination, null handling, and window functions.

## Security

- Database passwords are not committed.
- Azure deployment uses managed identity for PostgreSQL.
- Local credentials are read from the ignored `.env` file.
- Upload and delete operations require HTTP Basic authentication configured with
  `APP_ADMIN_USERNAME` and `APP_ADMIN_PASSWORD`.
