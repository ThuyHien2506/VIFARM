-- Connect to the maintenance database named "postgres".
-- Keep Auto-commit enabled; select and execute one statement at a time.
-- WARNING: the first statement permanently deletes the existing database.
-- Replace "vifarm" if POSTGRES_DB or POSTGRES_USER has a different value.

DROP DATABASE IF EXISTS vifarm WITH (FORCE);
CREATE DATABASE vifarm OWNER vifarm ENCODING 'UTF8' TEMPLATE template0;
