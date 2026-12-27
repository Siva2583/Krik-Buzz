# Test and evaluator access

## Test accounts

There are no hard-coded demo passwords in this repository.

- **Fan:** create an account through the public **Create account** flow. Signup returns a bearer token and assigns the FAN role.
- **Admin:** the service bootstraps an ADMIN using `ADMIN_EMAIL`, `ADMIN_PASSWORD`, and optional `ADMIN_NAME`. These are deployment secrets and must not be committed. Provision evaluator admin credentials through a private/authorized channel only if admin-only functionality must be demonstrated.
- If the configured `ADMIN_EMAIL` already belongs to a FAN account, startup intentionally fails. Use a new email or promote the intended account in the database; do not erase the database to resolve the role conflict.

The contract test requires admin environment variables and creates test users plus a simulated delivery. It should use a disposable test database, not production.

## Automated checks

### Frontend

```sh
cd frontend
npm ci
npm test
npm run build