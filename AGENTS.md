# Everdeep

Пиши пользователю по-русски. Работай в корне репозитория `roga`. Перед правками проверь `git status --short`, сохрани чужие изменения и ограничься текущей задачей. Коммиты и публикацию делай по просьбе пользователя.

## Работа над задачей

1. До изучения кода примени [правила предметной области](docs/agents/domain.md). Для одной механики используй одинаковые термины в спецификации, коде и проверках.
2. Для задачи из `.scratch/` прочитай спецификацию фичи и саму задачу. Порядок выбора, зависимости и обновление карты Wayfinder смотри в [правилах трекера](docs/agents/issue-tracker.md). При разборе входящих задач используй [метки triage](docs/agents/triage-labels.md).
3. Для игровой механики опиши проверяемый сценарий в задаче. Укажи исходное состояние мира, действие игрока и ожидаемый результат. Если поведение зависит от стороны, отдельно опиши, что видит клиент и что меняется на сервере.
4. В результате укажи проверенные сценарии и команды. Если проверку в JayseVersion выполняет пользователь, оставь ему короткие шаги и ожидаемый результат. Успешная сборка подтверждает создание JAR, а поведение в мире требует отдельной проверки.

## Код и ресурсы

- Мод рассчитан на Minecraft Java 1.21.1 и NeoForge, сборка через ModDevGradle на JDK 21. Версии зависимостей и мода смотри в `gradle.properties`. При выборе API сверяйся с [документацией для 1.21.1](https://docs.neoforged.net/docs/1.21.1/).
- В `src/main/java/dev/jayse/everdeep/Everdeep.java` оставляй точку входа и подключение регистраций. Код механики размещай в пакете по её назначению под `dev.jayse.everdeep`. Создавай пакеты по мере появления кода.
- Тесты логики располагай в `src/test/java/dev/jayse/everdeep/`, повторяя пакет проверяемого класса. При исправлении ошибки воспроизведи её до правки и повтори тот же сценарий после.
- Игровое состояние меняй на логическом сервере. Экраны, рендеринг, ввод и импорты `net.minecraft.client` располагай в `dev.jayse.everdeep.client`. Подключай их только на физическом клиенте.
- Для новых ID используй `everdeep:lower_snake_case`. Сохраняй существующие ID при рефакторинге, от них зависят миры. Значение `Everdeep.MOD_ID` должно совпадать с `mod_id`.
- В `src/main/resources/assets/everdeep/` размещай `textures/`, `models/`, `blockstates/` и переводы в `lang/`. В `src/main/resources/data/everdeep/` размещай `recipe/`, `loot_table/`, `advancement/` и `tags/`.
- Метаданные редактируй в `src/main/templates/META-INF/neoforge.mods.toml`. Для файлов в `src/generated/resources/` меняй генератор и запускай `./gradlew runData`. Не дублируй один ресурс в ручном и сгенерированном деревьях.

## Сборка и проверка

Запускай Gradle Wrapper из корня проекта. На машине Jayse вне терминала VS Code подготовь окружение командами

```bash
export JAVA_HOME=/home/jayse/code/.jdk/temurin-21
export GRADLE_USER_HOME="$PWD/.gradle/user-home"
```

1. После изменений кода или ресурсов выполни `./gradlew build`. Проверь, что `build/libs/everdeep-<mod_version>.jar` содержит `dev/jayse/everdeep/Everdeep.class` и `META-INF/neoforge.mods.toml` с актуальной версией.
2. Для отдельной среды разработки используй `./gradlew runClient` или `./gradlew runServer`. Заранее согласуй долгие операции и запуск игры.
3. Проверь `git status --short`. Кэши, каталоги запуска, сборки и локальные настройки IDE оставляй вне Git. Укажи, что проверено, где лежит JAR и запускалась ли игра.

## Размещение в JayseVersion

Пользователь запускает профиль `/home/jayse/.minecraft/versions/JayseVersion`. Для проверки совместимости сверь параметры `--fml.mcVersion` и `--fml.neoForgeVersion` в `JayseVersion.json` с `gradle.properties`. Сохраняй профиль отдельно от среды разработки Gradle.

Устанавливай мод по просьбе пользователя, когда игра закрыта. Проверь, есть ли в `JayseVersion/mods/` предыдущий JAR Everdeep. Перед заменой сохрани его вне `mods/`. Копируй только основной JAR и проверь, что в `mods/` осталась одна версия Everdeep. Не меняй другие моды, миры и настройки профиля.

## Agent skills

### Issue tracker

Задачи и спецификации ведём в Markdown в `.scratch/<feature>/`. См. `docs/agents/issue-tracker.md`.

### Triage labels

Используем пять стандартных меток triage. См. `docs/agents/triage-labels.md`.

### Domain docs

Один контекст (single-context) с общим `GLOSSARY.md` и `docs/adr/`. См. `docs/agents/domain.md`.
