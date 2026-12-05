# PyFlink Environment Management

StreamPark manages one Python virtual environment for all PyFlink jobs of an instance. The
console builds the environment from a configured Python installation, publishes the archive to the
remote workspace, and injects the matching `python.*` options when a PyFlink job is submitted.

## Prerequisites

- Python on the console host. Use a version covered by `apache-flink` wheels (3.8–3.11 as of
  this writing); newer interpreters may fail to resolve the package during the build.
- A writable local workspace (`streampark.workspace.local`).
- A reachable remote workspace (`streampark.workspace.remote`) for `yarn-application`
  deployments. YARN reads the archive from there.

## Workflow

1. Open **Settings → PyFlink Environment**.
2. Enter the Python Home, and optionally a `requirements.txt` path and a PyFlink version.
3. **Validate and Generate Commands** checks the Python Home and requirements file, previews the
   generated commands, and reports whether the local and remote archives are ready.
4. **Build venv** queues a background build. Only one build runs at a time; the page polls the
   status every three seconds, shows streamed output, and offers **Cancel build**. The full log is
   also written to `<local workspace>/logs/pyflink/build-<id>.log`.
5. On success the archive is published to `<remote workspace>/python/venv.zip`. A publish failure
   is reported, but does not fail the build: deployments that share the console file system can
   still use the local archive.

## Produced artifacts

| Path | Content |
|---|---|
| `<local workspace>/python/build/venv` | The virtual environment. A previous environment is removed first, but only when it contains `pyvenv.cfg`, so a mistyped build directory cannot lose unrelated files. |
| `<local workspace>/python/venv.zip` | Archive with a top-level `venv/` directory. It is written to a temporary file and moved into place atomically, so a half-written archive is never published. |
| `<remote workspace>/python/venv.zip` | The published copy that `yarn-application` submissions read. |

Flink extracts `python.archives` under a directory named after the archive, so the interpreter of a
submitted job is `venv.zip/venv/bin/python3` (Windows builds expose
`venv.zip/venv/Scripts/python.exe`). The console pre-fills `python.executable` and
`python.client.executable` with that value when a PyFlink job is created.

## Permissions

| Permission | Grants |
|---|---|
| `pyflink:view` | Validation page, status polling |
| `pyflink:build` | Building and cancelling the environment |

Seed data grants `pyflink:view` to the developer role and `pyflink:view` + `pyflink:build` to the
team admin role. Users of the ADMIN type bypass these checks. Databases created before this feature
need the menu rows added manually; locate unused ids under menu `140600`:

```sql
insert into `t_menu` values (140601, 140600, 'pyflink view', null, null, 'pyflink:view', null, '1', 1, null, now(), now());
insert into `t_menu` values (140602, 140600, 'pyflink build', null, null, 'pyflink:build', null, '1', 1, null, now(), now());
```

## Supported deployment modes

| Mode | Supported | Reason |
|---|---|---|
| `local` | Yes | The console host provides the interpreter and the archive. |
| `remote` (standalone) | Yes | Requires a file system shared with the cluster. |
| `yarn-application` | Yes | The archive is published to the remote workspace and shipped with the application. |
| `yarn-per-job`, `yarn-session` | No | The cluster receives neither the script nor the archive. |
| `kubernetes-*` | No | Jobs are packaged into an image that does not contain Python. |

The console greys out unsupported modes for PyFlink jobs, and submission rejects them with an
explicit error.

## API

| Method | Path | Permission | Purpose |
|---|---|---|---|
| `POST` | `/flink/pyflink/check` | `pyflink:view` | Validate the Python home and requirements, preview commands, report archive readiness |
| `POST` | `/flink/pyflink/build` | `pyflink:build` | Queue a build and return the initial status |
| `GET` | `/flink/pyflink/build/status` | `pyflink:view` | Status of the running or most recent build |
| `POST` | `/flink/pyflink/build/cancel` | `pyflink:build` | Cancel the running build |

## Limitations

- One build at a time; each command has a 30-minute timeout.
- The archive is a single shared artifact. Rebuild it after changing the Python version or the
  requirements file.
- There is no automatic rotation of build logs or the archive.
- The job detail page shows the configured `python.executable`; the archive itself is global.
