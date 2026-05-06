# common

Shared types reused across modules. Currently just the `Challenge` interface that each challenge module implements (`OwaspOrderingChallenge`, `ChatbotChallenge`).

This module has no runtime dependencies and produces a plain library jar.

## Build

```bash
mvn -pl common -am install
```

## Test

There are no tests in this module. The `Challenge` contract is exercised via the challenge modules.
