-- schema.sql — creates the backend's metadata tables in MySQL.
--
-- Spring Boot runs this file every time the backend starts (spring.sql.init.mode=always in
-- application.properties). It is safe to run again and again:
--   * "CREATE TABLE IF NOT EXISTS" skips tables that are already there (no data is lost)
--   * the "role" step at the end only adds the column if it is missing (older databases)
--
-- It was generated from the JPA entities in Entity/ (Hibernate, MySQL dialect, Spring Boot's
-- naming rules), so the column names and types match the Java code exactly. If you change an
-- entity, update this file too (or the backend will fail on the missing / wrong column).
--
-- Tables are listed so that every table is created after the tables it points to
-- (its FOREIGN KEYs). Constraint names are Hibernate's, so tests that use
-- ddl-auto=create-drop can still drop them.

-- User accounts (login email, BCrypt password hash, role ADMIN / CLIENT)
CREATE TABLE IF NOT EXISTS users (
    create_at datetime(6) not null,
    updated_at datetime(6) not null,
    id binary(16) not null,
    email_id varchar(255) not null,
    password varchar(255) not null,
    role enum ('ADMIN','CLIENT') not null,
    primary key (id),
    constraint UKpwrpg821nujmmnavoq7s420jn unique (email_id)
) ENGINE=InnoDB;

-- Saved connections to source databases (used for seeding)
CREATE TABLE IF NOT EXISTS data_source (
    port integer not null,
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    id binary(16) not null,
    connection_name varchar(255) not null,
    credential_reference varchar(255),
    database_name varchar(255) not null,
    database_password varchar(255),
    database_username varchar(255) not null,
    host varchar(255) not null,
    primary key (id)
) ENGINE=InnoDB;

-- Sandboxes, each owned by a user
CREATE TABLE IF NOT EXISTS sandbox (
    created_at datetime(6) not null,
    updated_at datetime(6) not null,
    id binary(16) not null,
    user_id binary(16),
    sandbox_name varchar(255) not null,
    schema_status enum ('FAILED','IN_PROGRESS','NOT_INITIALIZED','SUCCESS'),
    status enum ('CREATING','DEGRADED','DESTROYED','FAILED','READY','STARTING','STOPPED','STOPPING'),
    primary key (id),
    constraint FKq0bmom6e51398y7x3jq267oq9 foreign key (user_id) references users (id)
) ENGINE=InnoDB;

-- Shadow database containers of a sandbox (Testcontainers)
CREATE TABLE IF NOT EXISTS containers (
    port integer,
    created_at datetime(6) not null,
    expires_at datetime(6),
    stopped_at datetime(6),
    updated_at datetime(6) not null,
    data_source_id binary(16),
    sandbox_id binary(16),
    jdbc_url varchar(1024),
    credential_reference varchar(255),
    database_name varchar(255),
    host varchar(255),
    id varchar(255) not null,
    image_name varchar(255),
    password varchar(255),
    username varchar(255),
    database_type enum ('MYSQL','POSTGRESQL'),
    schema_status enum ('FAILED','IN_PROGRESS','NOT_INITIALIZED','SUCCESS'),
    status enum ('CREATING','FAILED','REMOVED','RUNNING','STARTING','STOPPED','STOPPING','UNHEALTHY') not null,
    primary key (id),
    constraint UK8nnlyxhtw7uvcor9edcveha8x unique (data_source_id),
    constraint FK7lkvof3x9ca0voqsgwou05jby foreign key (data_source_id) references data_source (id),
    constraint FKar55gyj2ejshaqbj10wf0q958 foreign key (sandbox_id) references sandbox (id)
) ENGINE=InnoDB;

-- History of .sql schema imports into a container
CREATE TABLE IF NOT EXISTS schema_imports (
    completed_at datetime(6),
    created_at datetime(6) not null,
    started_at datetime(6) not null,
    updated_at datetime(6) not null,
    id binary(16) not null,
    sandbox_id binary(16) not null,
    checksum varchar(64),
    error_message varchar(4000),
    container_id varchar(255) not null,
    file_name varchar(255) not null,
    database_type enum ('MYSQL','POSTGRESQL') not null,
    status enum ('FAILED','IN_PROGRESS','NOT_INITIALIZED','SUCCESS') not null,
    primary key (id),
    constraint FKanv4vuye3m3w4j0fgdrmpl9qo foreign key (sandbox_id) references sandbox (id)
) ENGINE=InnoDB;

-- Data seeding jobs (copy data from a data source into a container)
CREATE TABLE IF NOT EXISTS seed_jobs (
    completed_tables integer,
    total_tables integer,
    completed_at datetime(6),
    created_at datetime(6) not null,
    started_at datetime(6),
    total_rows_inserted bigint,
    total_rows_read bigint,
    data_source_id binary(16) not null,
    id binary(16) not null,
    sandbox_id binary(16) not null,
    error_message varchar(2048),
    container_id varchar(255) not null,
    created_by varchar(255),
    consistency_mode enum ('SNAPSHOT','STANDARD') not null,
    seeding_mode enum ('FULL_DATABASE','SELECTED_TABLES') not null,
    status enum ('CANCELLED','CANCELLING','FAILED','INTERRUPTED','PARTIAL_FAILURE','QUEUED','RUNNING','SUCCESS','VALIDATING') not null,
    primary key (id),
    constraint FKscy3ekq6yhxo3gqricg2obfrb foreign key (container_id) references containers (id),
    constraint FK4tmgk3p6oq66kjk1cojmbul7k foreign key (sandbox_id) references sandbox (id),
    constraint FKcm9wswufar1e3lb4419lgalam foreign key (data_source_id) references data_source (id)
) ENGINE=InnoDB;

-- Per-table progress of a seeding job
CREATE TABLE IF NOT EXISTS seed_table_progress (
    completed_at datetime(6),
    rows_inserted bigint,
    rows_read bigint,
    started_at datetime(6),
    id binary(16) not null,
    seed_job_id binary(16) not null,
    error_message varchar(2048),
    table_name varchar(255) not null,
    status enum ('FAILED','PENDING','RUNNING','SKIPPED','SUCCESS') not null,
    primary key (id),
    constraint FKi87pemg6vlk36jj9dw8mgksjn foreign key (seed_job_id) references seed_jobs (id)
) ENGINE=InnoDB;

-- Upgrade for databases created before logins had roles: add users.role if it is missing.
-- (MySQL has no "ADD COLUMN IF NOT EXISTS", so we check information_schema first.)
SET @role_missing = (SELECT COUNT(*) = 0 FROM information_schema.columns
                     WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = 'role');
SET @add_role = IF(@role_missing,
                   'ALTER TABLE users ADD COLUMN role ENUM(''ADMIN'',''CLIENT'') NOT NULL DEFAULT ''CLIENT''',
                   'SELECT 1');
PREPARE add_role_stmt FROM @add_role;
EXECUTE add_role_stmt;
DEALLOCATE PREPARE add_role_stmt;
