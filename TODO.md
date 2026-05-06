# TODO

## Migrate to Jackson 3

Spring Boot 4 / Spring Framework 7 ships **Jackson 3** (`tools.jackson.databind.*`) as
the default WebClient codec. The rest of this project still runs on **Jackson 2**
(`com.fasterxml.jackson.databind.*`), so anything that reaches the WebClient codec
boundary as a Jackson 2 type explodes with:

```
Type definition error: [simple type, class com.fasterxml.jackson.databind.JsonNode]
```

For 2.0.0 we worked around it tactically: in `GitHubSCMUserValidationService` and
`GitlabSCMUserValidationService` we now read the response body as `String` and
parse with the injected Jackson 2 `ObjectMapper`. That keeps Jackson 2 working
end-to-end without leaning on Spring 7's default codec.

This is technical debt. The idiomatic Spring Boot 4 path is to migrate the whole
project to Jackson 3.

### Scope of the migration

Every Jackson 2 surface needs to move:

- `com.fasterxml.jackson.databind.ObjectMapper` → `tools.jackson.databind.ObjectMapper`
- `com.fasterxml.jackson.databind.JsonNode` → `tools.jackson.databind.JsonNode`
- `com.fasterxml.jackson.annotation.JsonProperty` → `tools.jackson.annotation.JsonProperty`
- `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` → `tools.jackson.datatype:jackson-datatype-jsr310`
- `JacksonConfig` `ObjectMapper` bean
- The model classes (Jackson annotations on records/POJOs)
- `RedisJsonService` and any Redis serializers
- The two SCM services — drop the read-as-String workaround once the codec
  speaks Jackson 3 natively
- `jjwt-jackson` — currently on Jackson 2; move to a JJWT release that targets
  Jackson 3, or use `jjwt-gson` instead

### Things to verify after the migration

- `mvn clean install` green (175 tests today; that number must hold or grow)
- All `bodyToMono(...)` calls round-trip without the `Type definition error`
- Redis JSON round-trip still works (`RedisJsonService` and `EventDetails`,
  `ClaimRecord`, `Completion`, etc.)
- JWT claims still parse (`TokenService`)
- The Snyk scan stays clean

### Why we deferred

- 2.0.0 already includes a major restructure, a Spring Boot major-version jump,
  and a JDK LTS jump. Adding a Jackson migration on top would inflate the blast
  radius and make a clean rollback harder if something regresses.
- The workaround is two methods and a clear comment, easy to delete when the
  migration lands.
- jjwt + Jackson 3 compatibility may need an upstream release.

### Suggested branch name

`migrate-jackson-3`
