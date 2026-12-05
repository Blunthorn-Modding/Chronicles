# Core architecture

This repository builds one Fabric mod: `chronicle_core`. Campaign rules and
assets live in the companion repositories. Minecraft/Fabric and build versions
are pinned in `gradle.properties`.

| Source under `src/main/java/io/github/chronicle/core/` | Responsibility |
| --- | --- |
| `ChronicleCore.java` | Common Fabric entry point and service registration |
| `server/`, `play/`, `campaign/` | Server authority, sessions and runtime holds |
| `authoring/`, `areas/`, `managed/`, `spawn/`, `loot/` | Reusable world authoring and managed content |
| `scenario/`, `roles/`, `progression/`, `ballots/` | Scenario registration, player roles and shared game services |
| `persistence/`, `history/` | Durable records and audit history |
| `network/`, `menu/`, `profile/` | Validated transport, shared editor models and character cards |
| `voice/` | Optional Simple Voice Chat integration |

Client code is under `src/client`; common code must not import Minecraft client
classes. Tests are under `src/test`. Runtime worlds/configuration do not belong
in the repository.

Core is published as the remapped Maven artifact
`io.github.chronicle:chronicle_core`. Companions declare an exact compile
version and an explicit Fabric runtime predicate. Core is installed separately;
its classes are never copied into companion source or bundled in their jars.
See the root README for staging and compatibility updates.
