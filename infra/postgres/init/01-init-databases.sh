#!/bin/bash
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    CREATE ROLE finflow_auth WITH LOGIN PASSWORD '${FINFLOW_DB_PASSWORD}';
    CREATE DATABASE auth_db OWNER finflow_auth;
    REVOKE ALL ON DATABASE auth_db FROM PUBLIC;

    CREATE ROLE finflow_payment WITH LOGIN PASSWORD '${FINFLOW_DB_PASSWORD}';
    CREATE DATABASE payment_db OWNER finflow_payment;
    REVOKE ALL ON DATABASE payment_db FROM PUBLIC;

    CREATE ROLE finflow_ledger WITH LOGIN PASSWORD '${FINFLOW_DB_PASSWORD}';
    CREATE DATABASE ledger_db OWNER finflow_ledger;
    REVOKE ALL ON DATABASE ledger_db FROM PUBLIC;

    CREATE ROLE finflow_fraud WITH LOGIN PASSWORD '${FINFLOW_DB_PASSWORD}';
    CREATE DATABASE fraud_db OWNER finflow_fraud;
    REVOKE ALL ON DATABASE fraud_db FROM PUBLIC;

    CREATE ROLE finflow_notification WITH LOGIN PASSWORD '${FINFLOW_DB_PASSWORD}';
    CREATE DATABASE notification_db OWNER finflow_notification;
    REVOKE ALL ON DATABASE notification_db FROM PUBLIC;
EOSQL
