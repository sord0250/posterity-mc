# Notes for Claude

## Before merging into main: run the smoke test

When asked to merge anything into `main`, first run the smoke test on the branch being merged
(after merging main into it, if it's behind):

```bash
server/smoke-test.sh
```

It builds both plugins, starts a real Paper server with them, runs console commands and checks
for errors from our code. It needs Java 25: if `java -version` is older, download a Temurin 25
JDK into the scratchpad and set `JAVA_HOME` to it (see the script's header).

- **Passed:** go ahead with the merge, and say in the reply that the smoke test passed.
- **Failed:** don't merge. Show the user what it reported, fix it on the branch, run it again,
  and only merge once it passes. If it fails for a reason that has nothing to do with the code
  (a download is blocked, no Java 25 can be found), say so and ask before merging anyway.

The smoke test doesn't play the game. For changes to NPC behaviour, menus or clicks, also say
which parts of `server/TESTING.md` the user should try in-game.
