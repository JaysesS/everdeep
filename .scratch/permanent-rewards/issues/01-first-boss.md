Status: resolved
Type: task
Blocked by: [Волны 03](../../waves/issues/03-schedule.md), [Цикл осады 03](../../siege-cycle/issues/03-clear.md)

# 01. Различить гибель босса и первую победу мира

[Спецификация](../spec.md) · [Сценарий 19](../spec.md#testing-decisions) · [Реестр №26](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что даёт повторная победа на десятой волне?

**Результат** — Первое прохождение даёт очки всему миру, каждый побеждённый босс учитывается в своей осаде.

**Сценарий** — Убить босса до конца зачистки и проиграть. Затем дважды пройти волну 10 в разных осадах мира и впервые 20. Повторить доставку событий.

**Зависимость** — Учитываются гибель обязательного босса и отдельно зачистка волны.

## Критерии приёмки

- [x] **Логический сервер** — Учитывает реальную гибель босса в итогах осады и праве на дополнительный выбор. Только первая победа на каждом номере сразу даёт 2 очка. Мини-босс не засчитывается.
- [x] **Данные для игроков** — Видны разовые начисления 0, 2, 0, 2 и по одному учёту каждого убитого босса в своей осаде. После загрузки история общая.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Логический сервер учитывает гибель обязательного босса в осаде, переносит число в итоги поражения и хранит первые победы по номерам волн вместе с очками мира. До показа обоим игрокам сохраняется один результат. Предварительное решение для старого рекорда и первая модель описаны в [спецификации](../spec.md#гибель-босса-и-первая-победа) и [балансе](../../balance/spec.md#постоянные-награды).

В FirstBossTest два участника получили за тройку осад разовые начисления 0, 2, 0, 2 и по осадам 1, 1, 2 права на дополнительный выбор. Сверены чат и итоги после загрузки, ошибочный ранг, мини-босс, повтор событий, гибель команды в тот же тик, запись до возвращения наблюдателя и перенос рекорда. При прерывании пересчёта запись перед сообщением сначала позволяла вернуть погибшего врага. Тест воспроизвёл ошибку, после переноса отметки до отправки повтор отвергается. IncomeSaveTest сверяет также старые бои формата 19.

- `./gradlew -q test --tests '*FirstBossTest'` — 6.
- `./gradlew -q test --tests '*Golem*Test' --tests '*Income*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*BattleEntitiesTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*ClearanceTest' --tests '*Observer*Test' --tests '*OfflineAllyTest'` — 310.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Pause*Test' --tests '*Admission*Test' --tests '*InventoryLossTest' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*Core*Test' --tests '*TeamHealthTest' --tests '*MiningRecoveryTest' --tests '*Shop*Test'` — 289.
- `./gradlew -q build` — проверено 1532, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 186 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены учёт в Siege, History, Wave, SiegeDisplay, SiegePlayers и SiegeData. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Minecraft не запускался. Сеть и отображение в игре проверяются в 00.27–28. Выдача при поражении относится к 12.02–04, книга к 14.06.

**Исправление после приёмки 5e286d1.** Воспроизведены три расхождения. Снимок содержал уже потраченную стрелу, у камня успевала сохраниться только первая из двух жертв (16 монет из 18), нулевая сводка отсутствовала. Уведомление и запись теперь следуют за завершением обработки летящих снарядов тика. Проверены остаток боеприпасов, отсутствие повторного попадания, враги и заработок после загрузки. Проверены 0 боссов и 0 очков через доставку итога и повторный вход. Два независимых примера приёмки повторены через `java -ea` с JAR и классами Check, CheckZero. Оба прошли.

- `./gradlew -q test --tests '*FirstBossTest'` — 9.
- `./gradlew -q test --tests '*Golem*Test' --tests '*Income*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*BattleEntitiesTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*ClearanceTest' --tests '*Observer*Test' --tests '*OfflineAllyTest' --tests '*Weapon*Test' --tests '*Projectile*Test' --tests '*Launcher*Test' --tests '*Turret*Test'` — 538.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Pause*Test' --tests '*Admission*Test' --tests '*InventoryLossTest' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*Core*Test' --tests '*TeamHealthTest' --tests '*MiningRecoveryTest' --tests '*Shop*Test'` — 289.
- `./gradlew -q build` — проверено 1535, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 186 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены завершение залпа и показ сводки в Siege и SiegeDisplay. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

## Comments

Приёмка 5e286d1 обнаружила запись попадания турели в босса до удаления стрелы. Проверить снимок при убийстве одиночным выстрелом и при попадании камня по площади, затем восстановление без повторного урона. Зависимая 12.03 остаётся закрыта для начала работ.
