# ChatGPT builder milestone — 0.2

## Reference and protocol

The user requested ChatGPT account login instead of an API key. PUB implements OpenAI's documented "Sign in with ChatGPT" public-client pattern (see the official references below) under `agent_name_hint=PUB`:

- Authorization: `https://auth.openai.com/api/accounts/authorize`.
- Resource: `https://api.openai.com/v1`.
- First registration uses `dynamic_agent_client`; code exchange uses the issued `oaiapp_…` client ID. Returning sign-in retains the issued ID and checks the verified subject.
- Callback binds **only** `127.0.0.1` on an ephemeral port at `/auth/callback`, started before opening the external system browser. URI is identical in authorization and token exchange. Requests have bounded size/time; duplicate query parameters and mismatched state are rejected. Listener ends on completion, cancellation or timeout.
- Scope: `openid profile email offline_access resource.invoke chatgpt.tokens.use.direct`.
- Token endpoint: `https://auth.openai.com/api/accounts/oauth/token`, form-encoded code + PKCE verifier, no client secret or API key.
- ID-token signature is verified with Nimbus JOSE against OpenAI's fixed JWKS endpoint; only RS256/ES256 are accepted. Issuer, audience, subject, expiry, issued-at, not-before, nonce and multiple-audience authorized party are checked.
- Granted scopes must include both direct plan use and resource invocation. The callback page asks the user to return to PUB before exchange, accounting for Android foreground networking restrictions.
- Refresh is serialized; rotating credentials and expiry are saved atomically. The original validated account subject is retained. HTTP errors are mapped to bounded user-facing messages; raw server/token bodies are not displayed or logged. For a refused request of an app, the HTTP status and OpenAI's error code, type and parameter names are written to Android's log, never the message or the request.
- One session serves the whole process (`ChatGptAuth.shared`), for the builder and for AI inside apps (ai-in-apps.md). Tokens are renewed, replaced and removed under one lock. Apps' requests have their own HTTP dispatcher and timeouts, so they do not wait for a build and cancelling one side does not stop the other.
- Model catalog comes from `/v1/models`; only `visibility=list` entries appear, in server order. Inference calls `/v1/responses` with `store=false`, `stream=true`, an array of messages in `input` (one user message from the builder; the turns of a conversation from an app), and the model chosen for the job (`docs/agent-harness.md`). Only a successfully completed output stream can produce a draft. Cancellation is explicit. When ChatGPT refuses a model and the user left the choice to PUB, the request is tried once on another model and the user is told; there are no silent inference retries.
- Logout discovers the revocation endpoint from OpenAI's OIDC configuration, restricts it to the HTTPS auth host, attempts refresh-token revocation, then clears local credentials. Failed remote revocation is disclosed.

Official references checked during implementation:

- https://developers.openai.com/siwc/token-sharing-open-source/sign-in
- https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference
- https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions
- https://developers.openai.com/siwc/website

## Package and execution flow

Model output contains exactly `name`, `description`, `capabilities`, and `source` (0.5.0 added the optional `assets` and `icon`; a generation response may also carry a `tests` array, which is removed and validated separately before the package is parsed; see docs/behavior-checks.md). Metadata, source size, JSON depth, capability allowlist and field set validate before preview. No model-supplied ID, entrypoint, path, URL or executable binary is accepted.

The host selects a random preview identity and launches the existing isolated runtime. Code defines `dispatch(jsonText)` returning a full native UI packet plus bounded effects. Text input events extend the original tuner contract. Generic `storage.save` stores an object under the current project only. The old `settings.save` effect, once restricted to the bundled tuner, is now rejected as an unknown effect. Current builds no longer bundle the tuner; it was a development fixture. Apps saved from it keep working. They persist with `storage.save` and still receive the tuner's legacy preferences in `init.settings`.

Save requires a successfully rendered packet without a runtime failure. It writes an atomic project file under a fresh UUID, copies preview state to that project, then opens the saved project. Permission decisions never transfer from a preview to the new saved identity. Switching stops capture and invalidates the previous runtime callbacks. Deletion removes the package, state and grant.

## Validation

JVM tests cover: PKCE RFC test vector; state/client binding; signed ID tokens and rejected issuer/audience/nonce/expiry/signature variants; bounded completed/incomplete/refused response streams; package path/capability rejection; generated input/storage behavior; original sandbox, pitch, tuner and policy tests.

Device tests cover preview → interaction → save → reopen → delete, separate project grants, denied INTERNET permission for the isolated UID even though the host has it, and encrypted-at-rest session roundtrip using a separate dummy test file. The original microphone lifecycle and Binder isolation tests remain.

Live ChatGPT sign-in, account-specific model loading, Tip Calculator generation, isolated preview, local saving and reopening after process restart were observed on the phone. See verification.md for exact arithmetic checks and remaining limits.

Additional protocol reference: https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations
