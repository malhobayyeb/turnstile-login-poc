## Summary
-

## Scope
- [ ] `poc-backend`
- [ ] `poc-web`
- [ ] `poc-android`

## Verification
- [ ] `poc-backend` stays pinned to Java 8 and Spring Boot 2.7.16
- [ ] No live Turnstile keys, secrets, or local config files are committed
- [ ] Relevant builds pass (`mvn package`, `node --check`, `./gradlew :app:assembleDebug`)
- [ ] Manual smoke test completed for affected flows
