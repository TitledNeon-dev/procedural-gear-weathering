# Вклад в Procedural Gear Weathering

Спасибо за интерес к развитию **Procedural Gear Weathering («Шрамы и Стихии»)**!

## Настройка среды разработки

1. Установите **JDK 25** (например, Eclipse Temurin 25 — требуется для Gradle + Fabric Loom 1.20+; байткод мода собирается с таргетом Java 21).
2. Клонируйте репозиторий:
   ```bash
   git clone https://github.com/TitledNeon-dev/procedural-gear-weathering.git
   cd procedural-gear-weathering
   ```
3. Откройте проект в **IntelliJ IDEA** (рекомендуется) или **VS Code** как Gradle-проект.
4. Проверьте сборку и запуск клиента:
   ```bash
   ./gradlew build
   ./gradlew runClient
   ```

## Архитектурные принципы

При внесении изменений придерживайтесь ключевых правил проекта:

1. **100% Client-Side:** Мод не должен требовать серверной части и не должен ломать подключение к vanilla-серверам.
2. **Независимость от ресурс-паков:** Не добавляйте вручную нарисованные варианты для каждого предмета — эффекты должны работать процедурно с любым активным `TextureAtlasSprite`.
3. **Бюджет FPS:** Избегайте тяжёлых аллокаций и сканирования блоков на каждый кадр. Используйте троттлинг тиков и кэширование процедурных текстур/масок.
4. **Чистая совместимость:** Помните о популярном стеке рендеринга Fabric (Sodium, Iris, Lithium).

## Ветки и коммиты

- Основная ветка: `main`
- Именование веток: `feat/<name>`, `fix/<name>`, `perf/<name>`, `docs/<name>`
- Формат коммитов (Conventional Commits):
  - `feat(sensor): detect nearby campfires and furnaces for frost melting`
  - `fix(render): clamp wear stage for unbreakable items`
  - `perf(cache): reuse alpha silhouette mask across damage ticks`
  - `docs: update rendering pipeline diagram`

## Перед отправкой Pull Request

- Убедитесь, что `./gradlew build` проходит без ошибок и предупреждений компилятора.
- Протестируйте изменения в `./gradlew runClient` (желательно с ванильными текстурами и сторонним ресурс-паком 32x/64x).
- Опишите визуальный результат в PR (скриншоты или короткое видео сильно ускорят ревью).
