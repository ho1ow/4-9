-- Runs only on a fresh data volume. For an existing volume run once:
--   docker exec kronyka-postgres psql -U kronyka -d kronyka -c "CREATE EXTENSION IF NOT EXISTS pg_stat_statements"
CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
