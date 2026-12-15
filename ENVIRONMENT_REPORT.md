# FinFlow Development Environment Audit Report

**Audit Timestamp (Local):** 2026-12-14T12:56:00+05:30 (Updated post-installation)  
**Project Directory:** `C:\Users\ARYAN\Desktop\finflow-payment-platform`

---

## 1. Operating System & Hardware Summary

| Attribute | Observed Value |
|---|---|
| Operating System | Windows 11 Home (Registry `ProductName`: `Windows 10 Home`, `DisplayVersion`: `25H2`) |
| OS Version / Build | `10.0.26200.9445` (Build `26200`, UBR `9445`) |
| CPU Architecture | `AMD64` (`X64`), 12 logical processors |
| Total Physical RAM | `15.74 GB` (`2.63 GB` free at initial audit) |
| Disk Space (`C:\`) | `303.23 GB` total / `78.47 GB` free (pre-install) |
| Disk Space (`D:\`, `E:\`, `F:\`, `H:\`) | `D:\` `37.73 GB` free; `E:\` `5.17 GB` free; `F:\` `49.48 GB` free; `H:\` `18.65 GB` free |
| Package Managers | `winget v1.29.290` (`choco` and `scoop` not installed) |
| Virtualization / WSL | `WSL 3.0.5.0` (Kernel `6.18.58.1-1`, `WSLg 1.0.79`) installed; hardware hypervisor detected; `Virtual Machine Platform` enabled via `wsl.exe --install --no-distribution` (**reboot required** to activate WSL 2) |

---

## 2. Software Audit

Classification legend:
- **Installed and compatible**
- **Installed but incompatible**
- **Missing**
- **Installation failed**

| Software | Installed Version | Required Version | Installation Status | Compatibility Status | Required Action |
|---|---|---|---|---|---|
| JDK | Eclipse Temurin `21.0.13.1+2-LTS` (`C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot`); Oracle JDK `17.0.12` also present | Java 21 or compatible supported LTS | Installed | **Installed and compatible** | None (`JAVA_HOME` updated to JDK 21; `javac`/`java` verified) |
| Maven | Apache Maven `3.9.12` (`C:\maven`) | Compatible stable version | Installed | **Installed and compatible** | Verified on host using JDK `21.0.13.1` (`mvn -version`); include Maven Wrapper (`./mvnw`) in services |
| Node.js | `v24.16.0` (`C:\Program Files\nodejs\node.exe`) | Active LTS version | Installed | **Installed and compatible** | None |
| npm | `11.13.0` (`C:\Program Files\nodejs\npm.ps1`) | Compatible version | Installed | **Installed and compatible** | None |
| PostgreSQL | Local PostgreSQL `18.4` (`postgresql-x64-18` Running on `5432`) + **Option B** containerized strategy | Supported stable version | Installed | **Installed and compatible** | **Option B selected:** Dockerized PostgreSQL will bind host port `5433:5432` (configured in `.env.example`) to avoid conflict with local PostgreSQL 18 on `5432` |
| Redis | Container-based via Docker Compose (`redis:7-alpine`) | Compatible Redis server or alternative | Not installed natively (Docker-based) | **Missing** (pending Docker daemon start) | Start after Windows reboot and Docker Desktop launch |
| Docker Desktop | `4.102.0` (`Docker version 29.10.1, build c48360f`) | Current compatible version | Installed | **Installed and compatible** (daemon pending reboot) | Reboot Windows to activate `Virtual Machine Platform` / `docker-users` membership, launch Docker Desktop, and accept license prompt |
| Docker Compose | `v5.8.1` (`docker compose version`) | V2 | Installed | **Installed and compatible** | None |
| Git | `2.43.0.windows.1` (`C:\Program Files\Git\cmd\git.exe`) | Supported version | Installed | **Installed and compatible** | None (`gh version 2.87.3` also installed) |
| AWS CLI | `2.43.7` (`aws-cli/2.43.7 Python/3.14.10 Windows/11 exe/AMD64`) | Version 2 | Installed | **Installed and compatible** | Configure credentials only when starting AWS deployment module |
| Python | `3.12.3` (`pip 24.0`, `venv` available) | Supported version for ML components | Installed | **Installed and compatible** | None |
| VS Code | `1.150.0` (`code.cmd`) | Optional | Installed | **Installed and compatible** | None (Optional) |

---

## 3. Database, Infrastructure, Ports & Compilation Verification

| Check | Result | Details |
|---|---|---|
| PostgreSQL server availability | **Running** | Local `postgresql-x64-18` is `Running` on `0.0.0.0:5432` and `::5432` (PID `7924`). |
| PostgreSQL connection | **Accepting connections (Auth enforced)** | `pg_isready.exe -h localhost -p 5432` returned `localhost:5432 - accepting connections`. `psql.exe -w -h localhost -p 5432 -U postgres -c "SELECT version();"` returned `fe_sendauth: no password supplied`. |
| Port conflicts | **Handled via Option B** | Local PostgreSQL uses `5432` and local `MySQL80` uses `3306`. `.env.example` sets `DB_PORT=5433` for containerized PostgreSQL. Ports `5433`, `6379`, `9092`/`9093`/`2181`, `8080`–`8086`, `3000`, `5173`, and `9090` are **free**. |
| Docker daemon availability | **Pending Reboot** | `docker` CLI (`29.10.1`) and `docker compose` (`v5.8.1`) are installed; daemon pipe `//./pipe/docker_engine` is not yet running because `Virtual Machine Platform` requires a Windows restart. |
| Redis & Kafka Docker readiness | **Pending Reboot + Docker Launch** | Will be verified once Docker Desktop starts after reboot. |
| Java 21 compilation | **Verified** | Compiled and executed a temporary Java class with JDK `21.0.13.1+2-LTS` (`JDK21_COMPILE_OK_21.0.13.1+2-LTS`). |
| Maven + JDK 21 integration | **Verified** | `mvn -version` reports Apache Maven `3.9.12` running on Eclipse Adoptium Java `21.0.13.1`. |
| Node.js execution | **Verified** | Executed `node -e "console.log('NODE_EXEC_OK')"` (`v24.16.0`). |

---

## 4. Remaining Manual Step Before Containerized Infrastructure Verification

1. **Restart Windows** so the newly enabled `Virtual Machine Platform` optional component and `docker-users` group membership take effect.
2. **Open Docker Desktop** once after reboot and accept the Docker Subscription Service Agreement if prompted.
3. Verify the daemon is running with:
   ```powershell
   docker info --format "{{.ServerVersion}}"
   ```
4. Once `docker info` succeeds, proceed to **Module 1** (and verify containerized PostgreSQL on `5433`, Redis on `6379`, and Kafka on `9092` when standing up local infrastructure).
