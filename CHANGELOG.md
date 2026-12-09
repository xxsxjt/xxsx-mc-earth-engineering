# Changelog

## [0.5.0] - 2026-12-09
### Visual & 3D Model Overhaul
- Replaced all flat `cube_all` blocks with sculpted multi-part 3D JSON models (`steam_boiler` idle/pressurized, `steam_turbine` idle/running, `ore_crusher` with visible twin corrugated rollers, hollow open-lattice `steel_truss`) with `HORIZONTAL_FACING`, `noOcclusion()`, custom `VoxelShape`s, and ambient steam plumes & dynamo arcs.
- Hand-redrew all 7 item sprites (brass-jawed mechanic wrench, manometer pressure gauge, wound copper coil, glowing arc capacitor cell, burlap ore sack, copper/gold crushed ore heaps) in Vanilla+ JAPPA 16x16 pixel art.
### Gameplay Depth
- `engineer_wrench` rotates engineering machines 90 degrees clockwise on right-click with crisp mechanical ratchet feedback.
- `steel_truss` is now climbable (`isLadder = true`) industrial structural scaffolding.
- `capacitor_cell` fires visible electric arc beams to nearby hostiles and recharges directly on running `steam_turbine` blocks.


All notable changes to `xxsx-mc-earth-engineering` are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added
- Standardized bilingual documentation (`README.md` + `README.zh-CN.md`) and repository governance files (`NOTICE.md`, `CONTRIBUTING.md`, `SECURITY.md`, `CHANGELOG.md`).
- Baseline summary: Earth: Engineering (地球：工程学) — NeoForge 26.1.2 Steam Boilers, Mechanical Kinetics & Industry Mod.
