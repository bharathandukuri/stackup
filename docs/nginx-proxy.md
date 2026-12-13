## Nginx Reverse Proxy Limits

[services/web-client/nginx.conf](file:///home/bharath/Projects/stackup/services/web-client/nginx.conf) currently sets explicit default limits on `/api/` requests:

| Directive | Current Value | Notes |
| --- | --- | --- |
| `client_max_body_size` | `1m` | Sufficient for JSON API payloads (auth, metadata, small code snippets). |
| `proxy_connect_timeout` | `10s` | Upstream TCP connect timeout to `assessment-service`. |
| `proxy_send_timeout` | `60s` | Timeout between successive writes to the upstream service. |
| `proxy_read_timeout` | `60s` | Timeout waiting for the upstream response. |

### When to Revisit

- **Large code submissions or file attachments:** Raise `client_max_body_size` (e.g., `5m` or `10m`) alongside matching `spring.servlet.multipart.*` / payload limits in `assessment-service` if submissions or test cases exceed 1 MB.
- **Code execution / grading requests:** Keep submissions **asynchronous** (enqueue job, return `202 Accepted` immediately, and poll/stream status) rather than raising `proxy_read_timeout` above `60s` so worker connections stay unblocked.
