# ViFarm

ViFarm is a decision support system for outdoor tomato farms. It brings field observations, weather forecasts, and leaf image analysis together so a farm manager can inspect conditions and assess crop risks. The report uses farms in Lam Dong as its study context; the software is organized around farms, zones, and crop cycles rather than a single location.

**Phase 1 (the Specialized Project deliverable) is complete.** This repository contains the system analysis and design, plus a working data acquisition and risk assessment pipeline. The remaining decision workflow was designed in the report and belongs to the graduation project phase. This README describes the code that exists now rather than a development roadmap.

## Current capabilities

| Area | Implemented behavior |
| --- | --- |
| Manager Web | Landing page, session login and logout, farm overview, field observations, Open-Meteo forecasts, leaf image results, risk summaries, and saved assessment explanations. TanStack Query refreshes observation data while the page is open. |
| Core API | Farm, zone, and crop cycle APIs; MQTT observation ingestion and validation; sensor channels and soil profiles; rejected-message records and source status; forecast synchronization; leaf image upload, storage, and AI integration. Swagger UI documents the endpoints. |
| Risk assessment | Six hazards: heat stress, water deficit, late blight, early blight, Septoria leaf spot, and bacterial spot. A manager can run all six for one zone or for every active crop cycle in a farm. Each hazard has its own result and trace, including an explicit insufficient-data status. Three disease hazards can combine environmental evidence with compatible leaf image evidence. |
| AI Service | ConvNeXt-Base classifies a leaf image into ten classes and returns calibrated class scores. The model reports image evidence for four disease classes; Core currently uses three of them in risk fusion. |
| Demonstration data | Development seed data and 19 Excel scenarios for the MQTT simulator. Scenarios can be shifted to the present without waiting days for historical readings. |

The schema includes tables for rules, work proposals, priority scoring, scheduling, approval, resource use, and decision tracing. Their application workflows are **not implemented yet**. Scheduled risk runs, the rules and proposals screens, Mobile/Worker, and automatic planning are also outside the Phase 1 implementation. A leaf image upload saves an AI result; it does not automatically start a new risk assessment. The manager can run an assessment from the Risk page.

## Repository layout

```text
apps/web/                  Manager Web (React, TypeScript, Vite)
services/core-service/     Core API (Java 21, Spring Boot, Spring Modulith)
services/ai-service/       Image training, evaluation, and FastAPI inference
services/iot-gateway/      Excel-to-MQTT simulator and scenarios
infra/                     Docker Compose, PostgreSQL schema and migrations, Mosquitto
scripts/                   Smoke tests, database utilities, and code checks
report/                    LaTeX report
docs/                      Design and implementation notes
```

## Prerequisites

- Docker Desktop with Docker Compose.
- Node.js and npm for the Web development server.
- Python and pip if you want to run the simulator or integration tests from the host.
- Java 21 and Maven if you want to build or test Core outside Docker.
- The ConvNeXt-Base checkpoint for real image inference. Download it using the link in the [AI Service README](services/ai-service/README.md) and place it at `services/ai-service/models/convnext_base/best_fp16.pt`. The calibration file is already in that directory.

Commands below use PowerShell and assume you start in the repository root. Use the repository's actual path; the commands do not depend on `D:\DACN`.

## Start the application

1. Create the local environment file and review the development credentials:

   ```powershell
   if (-not (Test-Path .env)) { Copy-Item .env.example .env }
   ```

   `VIFARM_DEV_EMAIL` and `VIFARM_DEV_PASSWORD` in `.env` seed the Manager account in the `dev` profile. The password must have at least 12 characters. The seed creates an account only when the email is absent; changing `.env` later does not reset an existing account's password. Set `VIFARM_MQTT_ENABLED=true` in `.env` before starting Core if you plan to send simulator data. Docker Compose does not load `.env` values into a separate host terminal running the simulator.

2. Start PostgreSQL, Mosquitto, Core, and AI Service:

   ```powershell
   docker compose -f infra/compose/docker-compose.yml up --build -d
   docker compose -f infra/compose/docker-compose.yml ps
   ```

   The first Core image build downloads Maven dependencies and can take several minutes. On a new PostgreSQL volume, the container initializes the schema and the Core `dev` profile seeds the Manager, farms, zones, crop cycles, sources, and demo data. A subsequent `up` keeps the existing database volume; it does not rerun the initialization script. Core uses `ddl-auto: validate` and does not apply SQL migrations automatically. For an existing volume with an older schema, apply the missing files in [database migrations](infra/db/migrations/) in date order before starting the new Core version. Do not reset a volume just to apply a migration.

3. Start the Web in another terminal:

   ```powershell
   Set-Location apps/web
   npm.cmd ci
   npm.cmd run dev
   ```

4. Open <http://127.0.0.1:5173/> and sign in with the Manager credentials from `.env`.

| Endpoint | Address |
| --- | --- |
| Core health | <http://127.0.0.1:8080/api/health> |
| Swagger UI | <http://127.0.0.1:8080/swagger-ui.html> |
| OpenAPI JSON | <http://127.0.0.1:8080/v3/api-docs> |
| AI health | <http://127.0.0.1:8000/health> |

Check that AI health reports `modelLoaded: true` before uploading an image. Core rejects an unavailable model or a development fallback result rather than saving it as a real inference. Swagger API calls can use the seeded Manager credentials through HTTP Basic authentication. The Web uses a server-side session cookie and CSRF protection; it does not store the password in browser storage.

To stop the containers while keeping their data, run:

```powershell
docker compose -f infra/compose/docker-compose.yml down
```

The Web development server is a separate process; stop it with `Ctrl+C` in its terminal. Avoid `down -v` unless you deliberately want to remove the PostgreSQL and image storage volumes.

## Try the data and risk flow

The seeded data lets you browse the Web immediately. To replay an Excel scenario, install the gateway dependencies and pass the same Manager credentials used in `.env` to the simulator terminal:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r services/iot-gateway/requirements.txt
$env:VIFARM_DEV_EMAIL = 'manager@example.local'        # use the value from .env
$env:VIFARM_DEV_PASSWORD = 'change-me-dev-only'         # use the value from .env
.\.venv\Scripts\python.exe services/iot-gateway/simulator.py services/iot-gateway/scenarios/dev_heat_stress_72h.xlsx --shift-to-now
```

The simulator normalizes supported units, publishes messages to Mosquitto, and gives replayed messages new IDs. Core validates and stores accepted observations. The [scenario directory](services/iot-gateway/scenarios/) also contains disease, soil water, missing-data, and unit-validation cases. Set `VIFARM_MQTT_ENABLED=true` and restart Core if the broker receives messages but no observations appear.

For image analysis, open the `POST /api/cycles/{cycleId}/leaf-images/analyze` operation in Swagger. Supply an **active crop cycle ID**, not a zone ID; `capturedAt` is optional. You can find the IDs through `GET /api/farms`, `GET /api/farms/{farmId}/zones`, and `GET /api/zones/{zoneId}/cycles`. The result and stored image appear under the **Quan sát** tab of **Dữ liệu quan trắc** in the Web.

To calculate risks, open **Rủi ro**, select a zone or leave **Tất cả khu vực** selected, and click **Đánh giá lại ngay**. The operation evaluates every supported hazard for the selected active crop cycles. Results and missing-input reasons appear on the Risk page; select a row to inspect its saved explanation. Disease calculations need complete environmental inputs for their required windows. An image classification alone can be displayed even when the combined disease risk remains `INSUFFICIENT_DATA`.

## Verify the source

Run these commands from the repository root after installing the corresponding dependencies:

```powershell
mvn.cmd -f services/core-service/pom.xml test
.\.venv\Scripts\python.exe -m unittest discover -s services/iot-gateway -p 'test_*.py'
Set-Location apps/web
npm.cmd run build
```

The Web build runs the source-language check, Biome lint, TypeScript check, and Vite production build. The Core test suite checks risk calculations, observation contracts, API behavior, weather handling, and module boundaries. The gateway tests check scenario conversion and replay behavior.

With the containers running, `scripts/integration_smoke.py` can verify the MQTT → Core → PostgreSQL and image → AI → Core paths. Pass `--full-risk` for the 72-hour heat-stress replay and `--weather` to exercise a live Open-Meteo sync. These checks create development observations and image records; the browser interface is checked separately.

```powershell
.\.venv\Scripts\python.exe scripts/integration_smoke.py --full-risk --weather
```

Core and Web source identifiers, comments, and logs use English. User-facing Web text lives in the locale files. The report uses Vietnamese; see the [LaTeX build guide](report/README.md) for its required packages and compilation command.
