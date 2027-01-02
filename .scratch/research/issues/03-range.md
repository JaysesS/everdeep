Status: resolved
Type: task
Blocked by: 01, [Орудия 01](../../weapons/issues/01-turret.md)

# 03. Достать дальнюю цель турелью

[Спецификация](../spec.md) · [Реестр №42](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Какая турель достанет цель в 21 блоке?

**Результат** — Турель поражает более далёкие цели независимо от своей редкости.

**Сценарий** — Сравнить заряженные обычную и легендарную турели до и после «Дальнего выстрела» по [сценарию 40](../../weapons/spec.md#testing-decisions).

**Зависимость** — Измеряется изменение дальности действующей турели после изучения.

## Критерии приёмки

- [x] **Логический сервер** — Поверх каждой редкости добавляет 4 блока. Исходные 12 и 20 становятся 16 и 24. С 21 блока после изучения стреляет только легендарная.
- [x] **Данные для игроков** — Видны итоговые дальности и одна потраченная стрела. Частота выстрелов прежняя.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

«Дальний выстрел» действует на ранее установленные и новые арбалетные турели. При выборе цели, запуске стрелы, осмотре и показе попадания используется итоговая дальность. Предмет в инвентаре показывает базовую и усиленную дальность. Решение и проверка описаны в [спецификации орудий](../../weapons/spec.md#арбалетная-турель).

В сценарии 40 цель на 21 блоке вне досягаемости обеих турелей до изучения. После него обычная с дальностью 16 сохранила стрелу, легендарная с дальностью 24 потратила одну. При проверке перезапуска обнаружено, что прежняя проверка предела 20 отбрасывала стрелу. Восстановили технологии до проверки полётов, повторили сценарий с загрузкой после первого шага. Оба игрока увидели одно попадание, 14 здоровья цели после 6 урона, остаток 0 и дальность 24. На всех пяти редкостях сравнили старую и новую установку, точную границу и точку за ней, перезарядку до первого разрешённого тика. В первой модели прибавка 4, интервалы прежние. Камнемёт остался без прибавки.

- `./gradlew -q test --tests '*LongShotTest' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*ProjectileTest'` — 215.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest' --tests '*Research*Test'` — 388.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest' --tests '*Repair*Test' --tests '*Ready*Test' --tests '*Return*Test' --tests '*Launcher*Test' --tests '*Pusher*Test' --tests '*Golem*Test'` — 525.
- `./gradlew -q build` — проверено 1608, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 229 ключей переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы осмотра, расчёта выстрела, загрузки технологий и снарядов. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Minecraft не запускался. Фактический осмотр, полёт, звук и строка попадания в игре ожидают 00.27–00.28.

**После приёмки 126644f.** Повторили выстрел с изученной технологией до появления прибавки в 13.03. Ошибка воспроизведена для 12 и 14 блоков. Валидация теперь допускает исходную нижнюю границу, верхняя по-прежнему зависит от технологии. В отдельной проверке через `javac -proc:none` и `java -ea` записали пять NBT старым JAR из ee7d9f6 после голосования и первого шага полёта. Загрузили их текущим JAR. Для каждой редкости получено одно попадание с прежней дальностью от 12 до 20, повторного расхода и потери стрелы нет.

- `./gradlew -q test --tests '*LongShotTest' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*ProjectileTest'` — 220.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest' --tests '*Research*Test'` — 388.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest' --tests '*Repair*Test' --tests '*Ready*Test' --tests '*Return*Test' --tests '*Launcher*Test' --tests '*Pusher*Test' --tests '*Golem*Test'` — 525.
- `./gradlew -q build` — проверено 1613, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 229 ключей переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены границы дальности при восстановлении снаряда. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

## Comments

Приёмка 126644f обнаружила потерю стрел обычной и необычной турелей при загрузке из ee7d9f6 с уже изученной технологией. 13.04 отложена до исправления и повторной проверки.
