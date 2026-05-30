# IoT API — Agent Guide

Backend REST API for the **iot-front** (Angular) IoT management UI. Devices check in over public endpoints; the UI manages devices, jobs, sensors, ports, users, and monitors live job execution.

## Stack

| Item | Value |
|------|--------|
| Runtime | Java 24, Kotlin 2.2 |
| Framework | Spring Boot 4, Spring Security OAuth2 Resource Server (JWT) |
| DB | H2 file `./data/iot` (JPA `ddl-auto=update`) |
| Default port | `8080` |
| API prefix | `/rest/iot` |

## Run locally

```bash
./mvnw spring-boot:run
```

Docker: `makedocker.bat` → image `iot-api:latest`, saved as `api.tar`.

Dev admin (seeded): `admin` / `admin` — change in production via `iot.security.*` in `application.properties`.

## Frontend (iot-front) integration

### Base URL

Point the UI API client at this service, e.g. `http://localhost:8080` or LAN host. CORS allows `http://localhost:*`, `http://127.0.0.1:*`, `http://192.168.*:*` (see `iot.cors.allowed-origin-patterns`).

### Authentication

1. `POST /rest/iot/auth/login` — body `{ "username", "password" }` → `{ "access_token", "token_type": "Bearer", "expires_in" }`
2. Send `Authorization: Bearer <access_token>` on all other `/rest/iot/**` routes except public ones below.

Other auth routes: `GET /rest/iot/auth/me`, `POST /rest/iot/auth/change-password`.

### Public (no JWT)

- `/rest/iot/checkin/**` — device check-in from firmware
- `/rest/iot/auth/login`
- `/rest/iot/time/now` — server time sync for UI

### JSON conventions

- Entities use **snake_case** FK fields in JSON: `device_id`, `jobtype_id`, `jobgroup_id`, `enable_logs`
- Nested relations may appear when loaded: `device`, `jobtype`, `jobgroup`
- `@JsonIgnoreProperties(ignoreUnknown = true)` on most models — extra UI fields are tolerated on read; prefer matching server shape on write
- Dates in search DTOs: ISO `yyyy-MM-dd'T'HH:mm:ss.sss'Z'` (`SearchOption.s`, `SearchOption.e`)
- Running task `startedAt`: UTC pattern `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`

### Typical UI flows

| UI area | API |
|---------|-----|
| Login | `POST /rest/iot/auth/login` |
| Device list/edit | `/rest/iot/device/*` |
| Jobs per device | `GET /rest/iot/job/bydevice/{deviceId}`, `.../enabled` |
| Job editor | `GET/POST /rest/iot/job/get|add|edit`, ports `.../jobport/*`, sensors `.../jobsensor/*` |
| Job types dropdown | `GET /rest/iot/jobtype/list` |
| Live job monitor | `GET /rest/iot/task/running`, `POST /rest/iot/task/kill/{jobId}` |
| Humidity / voltage charts | `/rest/iot/humidity/*`, `/rest/iot/voltbatter/*` |
| Job history | `/rest/iot/joblog/*` (when `enable_logs` on job) |
| Import/export jobs | `GET /rest/iot/job/export`, `POST /rest/iot/job/import` |

## REST API map

All paths under `/rest/iot` unless noted.

| Controller | Base path | Main operations |
|------------|-----------|-----------------|
| AuthControl | `/auth` | login, me, change-password |
| UserControl | `/user` | list, get, add, edit, enable/disable, reset-password |
| DeviceControl | `/device` | CRUD, list, sn, live-json, import, update-ips |
| JobControl | `/job` | CRUD, list, sn, bydevice, load by MAC, export/import |
| JobTypeControl | `/jobtype` | CRUD, list, sn |
| JobGroupControl | `/jobgroup` | CRUD, list, sn |
| JobPortControl | `/jobport` | list/get by job, add, edit, save batch |
| JobSensorControl | `/jobsensor` | list/get, bydevice MAC, add, edit, save batch |
| JobLogControl | `/joblog` | get, byjob, bydate, sn |
| TaskControl | `/task` | running, kill |
| CheckinControl | `/checkin` | POST checkin, notify, GET by mac/ip/uptime, history |
| HumidityControl | `/humidity` | CRUD, list, bydevice, latest, bydate |
| VoltBatterControl | `/voltbatter` | CRUD, list, bydevice, latest, bydate |
| TimeControl | `/time` | now (public) |
| TestDataControl | `/dev` | seed-test-data (dev) |

Pagination: many list/search endpoints accept `SearchOption` — `{ "search", "page", "limit", "id", "s", "e" }`.

## Domain model (UI-relevant)

### Device (`iot_device`)

`id`, `name`, `code`, `ip`, `mac`, `description`, `version`, `lastupdate`, `lastcheckin`, `lastuptime`

Firmware loads jobs via MAC: `GET /rest/iot/job/load?mac=` or `/load/{mac}`.

### Job (`iot_job`)

| Field | UI meaning |
|-------|------------|
| `name`, `description` | Label + **machine-readable config** (see below) |
| `device` / `device_id` | Target device |
| `jobtype` / `jobtype_id` | Worker type (`solar`, `solarcheck`, …) |
| `enable` | Master on/off |
| `enable_logs` | Persist run events to `iot_joblog` |
| `runtime`, `waittime` | Seconds between cycles / after ports |
| `stimes`, `etimes` | Daily window, e.g. `"6:00 AM"`, `"6:00 PM"` |
| `sdate`, `edate` | Calendar range |
| `hlow`, `hhigh`, `tlow`, `thigh` | Thresholds (humidity / temp / solar rang) |
| `jobgroup` | Mutual exclusion group |
| `priority` | Ordering hint |
| `ports`, `sensors` | Transient on some responses; usually loaded via jobport/jobsensor APIs |

### Job types (seeded names)

| `jobtype.name` | Role |
|----------------|------|
| `readht` | Read humidity/temperature |
| `readv` | Read voltage/battery |
| `tempwork` | Temperature → ports |
| `portjob` | Port conditions from description |
| `solarcheck` | Solar reading → sets global `solarCanRun` |
| `solar` | Solar + port/sensor logic |
| `humidity`, `runhbyd1`, `readhumidity` | Humidity workers |

### Job `description` mini-language

Pipe-separated tokens, parsed in `run/*` workers:

| Token | Example | Used by |
|-------|---------|---------|
| `diff,<n>` | `diff,-590` | solar |
| `rang,<n>` / `range,<n>` | `rang,200` | solar threshold |
| `readv,<deviceId>` | `readv,2` | solar status line |
| `notrun,<days>` | `notrun,10,11,12` | solar skip days of month |
| `port,<name>,<value>` | `port,fastport,0` | portjob, solar |

Port conditions: see `PortJobConditionParser` / `PortConditionSupport`.

### Running tasks (`GET /rest/iot/task/running`)

```json
{
  "activeCount": 1,
  "bufferSize": 1,
  "heapMemory": { "usedBytes", "maxBytes", "committedBytes" },
  "tasks": [{
    "jobId", "jobName", "description", "deviceId", "deviceName",
    "jobTypeName", "running", "state", "startedAt"
  }]
}
```

`state` is human-readable progress, e.g. `runtime 60s`, `stopped: outside time range`, solar status lines.

**Schedule behavior:** If both `stimes` and `etimes` are set (or `sdate`/`edate`), long-running phases re-check the window every second and exit when outside it (`CheckTimeService.shouldContinueDuringRun`).

## Code layout

```
src/main/kotlin/me/pixka/iot/
  c/          REST controllers (*Control.kt)
  d/          JPA entities
  o/          Request/response DTOs
  r/          Spring Data repositories
  s/          Business services, schedulers (*JobRunner.kt)
  run/        Job worker implementations (*JobWorker.kt)
  config/     Security, CORS, properties
```

Scheduled runners poll every ~5s (`SolarJobRunner`, `TempJobRunner`, etc.) and start workers via `TaskService`.

## Change guidelines

- **API contract**: Changing `d/` or `o/` fields affects **iot-front** — update UI models and forms together.
- **New job type**: Add worker in `run/`, register in `JobWorkerFactory`, seed name in `JobTypeSeeder`, document description tokens here.
- **Auth**: Keep checkin and login public; everything else under `/rest/iot/**` stays authenticated.
- **DB**: `data/iot.mv.db` is local dev data — do not commit unless intentional.
- **Tests**: `./mvnw test`; prefer unit tests for `s/` logic (e.g. `CheckTimeServiceTest`).

## Related repo

**iot-front** — Angular UI consumer of this API. When adding endpoints, mirror paths under `/rest/iot/...` in the front HTTP service layer and align field names with entity JSON above.
