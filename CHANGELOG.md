# Changelog

Все заметные изменения в проекте **Procedural Gear Weathering («Шрамы и Стихии»)** документируются в этом файле.

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/), проект придерживается [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Базовая структура Fabric-мода для Minecraft 1.21.11 (Mojang official mappings, Java 21, client-only).
- Каркас клиентской инициализации (`GearWeatheringClient`), JSON-конфигурации (`GearWeatheringConfig`) и трекера состояний (`WeatheringTracker`, `GearWeatheringState`, `DurabilityStage`).
- Архитектурная документация ([docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)), README, лицензия MIT, шаблоны GitHub Issues/PR и CI-пайплайн сборки.
