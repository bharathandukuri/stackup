## Nginx Reverse Proxy Limits

[services/web-client/nginx.conf](file:///home/bharath/Projects/stackup/services/web-client/nginx.conf) currently sets explicit default limits on `/api/` requests:

| Directive | Current Value | Notes |
| --- | --- | --- |
| `client_max_body_size` (`/api/`) | `1m` | Default limit for JSON API payloads (auth, metadata, small requests). |
| `client_max_body_size` (`/api/mcqs(/.*)?`) | `25m` | Scoped upload limit for multipart MCQ create/update payloads with images (shares [nginx-api-proxy.conf](file:///home/bharath/Projects/stackup/services/web-client/nginx-api-proxy.conf)). |
| `proxy_connect_timeout` | `10s` | Upstream TCP connect timeout to `assessment-service`. |
| `proxy_send_timeout` | `60s` | Timeout between successive writes to the upstream service. |
| `proxy_read_timeout` | `60s` | Timeout waiting for the upstream response. |

### When to Revisit

- **Large code submissions or additional upload routes:** Add another scoped `location` including `/etc/nginx/includes/api-proxy.conf` alongside matching `spring.servlet.multipart.*` / payload limits in `assessment-service` rather than raising the global `1m` `/api/` limit.
- **Code execution / grading requests:** Keep submissions **asynchronous** (enqueue job, return `202 Accepted` immediately, and poll/stream status) rather than raising `proxy_read_timeout` above `60s` so worker connections stay unblocked.
