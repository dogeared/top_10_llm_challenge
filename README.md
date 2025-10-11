# OWASP Top 10 LLM Challenge

A Spring Boot application that gamifies learning about the [OWASP Top 10 for Large Language Models (LLM) Applications](https://owasp.org/www-project-top-10-for-large-language-model-applications/). Players correctly order the OWASP Top 10 LLM vulnerabilities and win prizes.

## Overview

### What is this?

This application presents a challenge where participants must correctly order the OWASP Top 10 for LLM vulnerabilities (2025 edition). Players who successfully complete the challenge receive a completion token that can be exchanged for a reward.

### How does it work?

1. **Get the Challenge**: Request a randomized list of OWASP Top 10 LLM vulnerability titles via the `/api/challenge` endpoint
2. **Submit the Order**: Submit your ordered list back to the application
3. **Verify Completion**: Create a public repository (GitHub or GitLab) with your completion token
4. **Claim Prize**: Submit your repository URL to receive an eGift card

### Key Features

- **Token-based verification**: JWT tokens ensure challenge integrity
- **SCM Integration**: Supports GitHub and GitLab for completion verification
- **Rate Limiting**: Built-in protection against abuse using Bucket4j
- **Leaderboard**: Public leaderboard showing top completions with robohash avatars
- **Event Management**: Support for multiple concurrent events with configurable start/end dates and prize pools
- **Anti-fraud**: Account age verification and one-prize-per-user enforcement

## Configuration

### Prerequisites

- **Java 21** or higher
- **Maven 3.6+**
- **Redis** (for caching and session management)
- **eGifter API credentials** (for prize distribution)

### Environment Setup

The application uses `application.yml` for configuration. Key configuration sections include:

#### Application Settings

```yaml
application:
  base-url: http://localhost:8080
  scm-account-min-days: 90  # Minimum age for SCM accounts
  completion-file-max-size: 2048  # Max size in bytes for completion files
  num-leaderboard: 100  # Number of entries shown on leaderboard
```

#### Token Configuration

```yaml
application:
  tokens:
    shared-secret: your-secret-key-here
    challenge:
      expiration: 3000  # Challenge token expiration in ms
    completion:
      expiration: 86400000  # 24 hours in ms
```

#### SCM Provider Configuration

```yaml
application:
  scm:
    github:
      api-base-url: https://api.github.com
    gitlab:
      api-base-url: https://gitlab.com/api/v4
      graphql-base-url: https://gitlab.com/api/graphql
      access-token: your-gitlab-token
```

#### eGifter Integration

```yaml
egifter:
  api-base-url: https://rewards-api.egifter.com
  api-access-token: your-egifter-token
  api-email: your-email@example.com
```

#### Rate Limiting

Rate limiting is configured using Bucket4j:

```yaml
bucket4j:
  enabled: true
  filters:
    - url: /api/.*
      rate-limits:
        - bandwidths:
            - capacity: 5
              refill-capacity: 1
              time: 1
              unit: minutes
```

#### Redis Configuration

Configure Redis for session and cache management:

```yaml
spring:
  redis:
    host: localhost
    port: 6379
```

### Event Configuration

Events are stored in Redis with the following structure:

- Event name (from hostname or custom header)
- Start and end dates
- Maximum prizes
- Prize value
- Timezone for display

## Interaction Instructions

### For Players

#### Step 1: Get the Challenge

**Request:**
```bash
curl -X GET http://localhost:8080/api/challenge
```

**Response:**
```json
{
  "titles": [
    "Unbounded Consumption",
    "Prompt Injection",
    "Supply Chain",
    ...
  ],
  "token": "eyJhbGciOiJIUzI1NiJ9..."
}
```

#### Step 2: Submit Your Answer

**Request:**
```bash
curl -X POST http://localhost:8080/api/challenge \
  -H "Content-Type: application/json" \
  -d '{
    "orderedList": [1, 0, 2, 3, 4, 5, 6, 7, 8, 9],
    "token": "eyJhbGciOiJIUzI1NiJ9..."
  }'
```

**Successful Response:**
```json
{
  "success": true,
  "completionToken": "eyJhbGciOiJIUzI1NiJ9...",
  "completionId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "messages": [
    "Congrats! You have successfully ordered the OWASP Top 10 for LLMs.",
    "Next Steps: Create a file with this json response.",
    ...
  ]
}
```

**Failed Response:**
```json
{
  "success": false,
  "messages": [
    "Incorrect order.",
    "Please try again."
  ]
}
```

#### Step 3: Create Repository File

1. Create a new repository on GitHub or GitLab
2. Create a JSON file in the repository root containing:

```json
{
  "completionId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "completionToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

3. Get the raw file URL from your SCM provider

**GitHub Example:**
```
https://raw.githubusercontent.com/username/repo/main/completion.json
```

**GitLab Example:**
```
https://gitlab.com/username/repo/-/raw/main/completion.json
```

#### Step 4: Claim Your Prize

**Request:**
```bash
curl -X POST http://localhost:8080/api/complete \
  -H "Content-Type: application/json" \
  -d '{
    "verifyUrl": "https://raw.githubusercontent.com/username/repo/main/completion.json"
  }'
```

**Response:**
```json
{
  "success": true,
  "completionId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "alias": "CyberTurquoiseShield",
  "messages": [
    "URL verification successful!",
    "Use the following information to claim your prize:",
    "Claim Link: https://...",
    "Claim Challenge Answer: XXXX"
  ]
}
```

#### View Instructions

**Request:**
```bash
curl http://localhost:8080/
```

Returns plain-text instructions with prize availability information.

#### View Leaderboard

**Request:**
```bash
curl http://localhost:8080/leaderboard
```

Returns an HTML leaderboard showing:
- Top 100 completions (configurable)
- Robohash avatars for each completion
- Anonymous aliases for privacy
- Completion timestamps
- Event details and prize information

### For Administrators

#### Starting the Application

```bash
# Build the application
mvn clean package

# Run locally
mvn spring-boot:run

# Or run the JAR
java -jar target/owasp-top10-llm-1.0.0.jar
```

#### Redis Key Patterns

The application uses Redis with the following key prefixes:

- `event:<event-name>`: Event configuration
- `complete:<event-name>:<scm>:<username>`: Prize completion records
- `egifter:<completion-id>`: Completion token storage
- `challenge:<token>`: Challenge order cache (short-lived)
- `order-success:<completion-id>`: Successful order records

#### Monitoring

Check application logs for:
- Challenge requests and submissions
- Prize claims and eGifter API calls
- Rate limiting events
- SCM API validation results

**Log Level Configuration:**
```yaml
logging:
  level:
    dev.dogeared: DEBUG
```

#### Event Management

Create or update events by storing event details in Redis:

**Key:** `event:<event-name>`

**Value (JSON):**
```json
{
  "maxPrizes": 100,
  "claimedPrizes": 0,
  "startDate": "2025-01-01T00:00:00Z",
  "endDate": "2025-12-31T23:59:59Z",
  "prizeClaimStartDate": "2025-01-01T00:00:00Z",
  "prizeClaimEndDate": "2025-12-31T23:59:59Z",
  "timezone": "America/New_York",
  "currencies": {
    "USD": {
      "eGifterProductId": "product-id-123",
      "prizeValue": 15,
      "culture": "en-US",
      "regions": ["United States of America"]
    },
    "EUR": {
      "eGifterProductId": "product-id-456",
      "prizeValue": 15,
      "culture": "en-GB",
      "regions": ["Austria", "Belgium", "France", "Germany", "Ireland", "Italy", "Netherlands", "Portugal", "Spain"]
    }
  }
}
```

**Field Descriptions:**
- `maxPrizes`: Maximum number of prizes available for this event
- `claimedPrizes`: Current number of prizes that have been claimed (auto-incremented)
- `startDate`: Event start date/time (ISO 8601 format)
- `endDate`: Event end date/time (ISO 8601 format)
- `prizeClaimStartDate`: Date/time when prize claims can begin
- `prizeClaimEndDate`: Date/time when prize claims end
- `timezone`: Timezone for displaying event dates
- `currencies`: Map of supported currencies with their details
  - `eGifterProductId`: Product identifier for eGifter API
  - `prizeValue`: Prize amount in the currency's denomination
  - `culture`: Culture code for eGifter API (e.g., "en-US", "en-GB")
  - `regions`: List of countries where this event is supported

### API Endpoints

| Endpoint | Method | Description |
|----------|--------|-------------|
| `/` | GET | Get challenge instructions (plain text) |
| `/api/challenge` | GET | Get a new randomized challenge |
| `/api/challenge` | POST | Submit an ordered list for validation |
| `/api/complete` | POST | Submit repository URL to claim prize |
| `/leaderboard` | GET | View the leaderboard (HTML) |

### Error Handling

Common error scenarios:

- **Invalid or expired token**: Token has exceeded its expiration time
- **Incorrect order**: The submitted order doesn't match the correct sequence
- **Account not old enough**: SCM account is younger than the minimum required days (default: 90)
- **Already won prize**: User has already claimed a prize for this event
- **Rate limit exceeded**: Too many requests from the same IP address
- **Event not active**: Event hasn't started yet or has already ended
- **No prizes remaining**: All available prizes have been claimed
