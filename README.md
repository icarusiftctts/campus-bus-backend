# Campus Bus Backend

[![CI](https://github.com/icarusiftctts/campus-bus-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/icarusiftctts/campus-bus-backend/actions/workflows/ci.yml)

Serverless backend for booking seats on LNMIIT's campus buses. Students book a seat and board with a QR code. Operators scan passengers, share the bus's location and report incidents.

Built with Java 17, Spring Boot 3.5, AWS Lambda, MySQL and Redis. The React Native apps live in [campus-bus-frontend](https://github.com/icarusiftctts/campus-bus-frontend), built by [Kavyansh Mittal](https://github.com/Kavyansh2006).

## Architecture

```mermaid
flowchart LR
    S[Student app] --> G[API Gateway]
    O[Operator app] --> G
    G --> L[Lambda handlers]
    L --> R[(MySQL via RDS Proxy)]
    L --> C[(Redis)]
    L --> B[S3: report photos]
    L --> I[IoT Core: live GPS]
    U[Cognito] --> L
```

Each endpoint is its own Lambda handler. Warm invocations reuse a static Spring context, and lazy initialisation keeps cold starts shorter.

## Design notes

**No overbooking.** A Redis lock per trip makes bookings for the same bus run one at a time. When a trip is full, the student joins the waitlist with a position. Some seats are held back for faculty.

**One scan per ticket.** Each QR code is a signed token tied to one booking and one trip, valid for 24 hours. A second lock stops two operators from scanning the same ticket at once.

**Separate logins.** Students sign in through Cognito with a college email. Operators have their own BCrypt-hashed credentials and 24-hour tokens.

## Endpoints

| Area | Handlers |
|---|---|
| Accounts | Register, login, Google sign-in, email validation, complete profile, get profile |
| Booking | Available trips, book, cancel, booking history |
| Operators | Login, today's trips, start trip, passenger list, scan QR |
| On the road | GPS updates over MQTT, incident reports with photos |

Request and response formats are in [docs/api-gateway.md](docs/api-gateway.md) and [docs/operator-app-integration.md](docs/operator-app-integration.md).

## Build and test

```bash
mvn package
```

This runs the tests and builds one shaded JAR in `target/` for all the Lambda functions. The tests mock the database and Redis, so they need no AWS account.

## Configuration

| Variable | Purpose |
|---|---|
| `RDS_PROXY_ENDPOINT`, `DB_USERNAME`, `DB_PASSWORD` | MySQL connection |
| `REDIS_ENDPOINT` | Redis host for locks and caching |
| `AUTH_SECRET_KEY`, `QR_SECRET_KEY` | Token signing keys, at least 32 characters each. There is no default |
| `COGNITO_USER_POOL_ID`, `COGNITO_CLIENT_ID` | Student sign-in |
| `MISCONDUCT_PHOTOS_BUCKET` | S3 bucket for report photos |

## Repository layout

```
src/main/java/com/campusbus/
├── lambda/       One handler per endpoint
├── entity/       JPA entities
├── repository/   Queries for bookings, trips and waitlists
├── util/         Token signing and validation
└── config/       Database, Redis and security setup
db/               Schema, indexes, timetable seed data
docs/             API reference and AWS deployment guides
scripts/          Deployment helpers
```

## Not finished yet

- The QR scan and trip creation endpoints need role checks before a public launch.
- Blocked students cannot book, but nothing issues no-show penalties automatically yet.

## License

[MIT](LICENSE)

## Author

[Praneel Dev](https://github.com/icarusiftctts)
