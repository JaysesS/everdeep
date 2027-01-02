Status: resolved
Type: task
Blocked by: 01, 02

# 03. Получить отдельный выбор за каждого босса

[Спецификация](../spec.md) · [Сценарии 18, 19](../spec.md#testing-decisions) · [Реестр №26, 183, 185](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Может ли один рецепт выпасть повторно?

**Результат** — За длинную осаду команда последовательно получает несколько разных открытий или очки.

**Сценарий** — После побед на 10 и 20 проиграть на 21. Взять рецепт первым, исчерпать открытия и повторить исход. Сравнить с повторной десятой в новой осаде.

**Зависимость** — Число последовательных выборов определяется зарегистрированными боссами.

## Критерии приёмки

- [x] **Логический сервер** — За два босса всего три выбора, гарантия выдана один раз. После каждого пересобирает предложения без открытого. Если остались лишь очки, начисляет за каждый оставшийся выбор без пустого голосования.
- [x] **Данные для игроков** — Команда видит номер, оставшиеся варианты и полный список выданного. Повторная победа даёт выбор без повторных разовых очков.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Открытый рецепт не повторяется. За поражение на 21-й после двух боссов сервер начисляет одну гарантию и проводит три отдельных выбора. После каждого выдаёт следующий список без открытий, сбрасывает голоса и время. Когда остаются только очки, выдаёт весь остаток сразу. На клиенте видны номер выбора, варианты и отметка игрока. В чате оба участника видят полный перечень и баланс. Номер сетевого канала наград повышен до 5, обе стороны нужно обновить вместе.

Сценарии 18 и 19 проверены в коде. За гибель босса до зачистки, первую победу на 10-й и повторную с последующей 20-й доступны соответственно 2, 2 и 3 выбора с учётом основного. Разовых очков за повтор нет. Проверены открытие турели, очки и скидка подряд, отклонение старой кнопки, Esc, выдача 5 или 7 очков по первой модели, баланс после загрузки. Воспроизведены и исправлены повторная отправка кнопок при смене режима, пропуск результата при возрождении и потеря выборов при переносе формата 26, в том числе когда остаются только очки. Порядок переноса предварительный, описан в спецификации. Прерывание серии с выходом всех игроков проверяется в 12.04. Minecraft не запускался, реальные пакеты и отрисовка остаются для 00.27–28.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*FirstBossTest' --tests '*RewardInputTest' --tests '*RewardDeliveryTest'` — 46.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 356.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1567, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключей переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены начисление и переход между выборами, чтение состояния и вывод результатов в Siege, PermanentRewards, SiegeData, SiegeDisplay, RewardPackets и RewardScreen. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

**Исправление после приёмки 4eb8bbf.** Воспроизведено повторное сообщение о гарантии при обычном возрождении после последнего выбора. До установки ядра возрождение обновляет сведения об итогах, включая список выданного и баланс, без повторного сообщения о гарантии. На обоих игроках проверены выдачи с остатком 3, 5 и 7 очков и два возрождения каждого. Игру не запускали.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*FirstBossTest' --tests '*RewardInputTest' --tests '*RewardDeliveryTest' --tests '*OrdinaryDeathTest' --tests '*WaitingModeTest' --tests '*OfflineAllyTest'` — 58.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 356.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1567, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключей переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены маршрут возрождения в Siege и сообщения об итогах в SiegeDisplay. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

**Исправление после приёмки 40b1c5c.** Воспроизведён пропуск сводки при возрождении с решающим голосом. После пересчёта возродившийся получает весь итог. В обоих случаях проверено точное содержимое чата и строки действий. После 1-й волны кнопки закрываются, после 21-й сразу доступны варианты второго выбора. Сообщение о гарантии не повторяется. Minecraft не запускался.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*FirstBossTest' --tests '*RewardInputTest' --tests '*RewardDeliveryTest' --tests '*OrdinaryDeathTest' --tests '*WaitingModeTest' --tests '*OfflineAllyTest'` — 59.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 357.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1568, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключей переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены путь обновления после возрождения в Siege, сводка и строка действий в SiegeDisplay. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

## Comments

Приёмка 4eb8bbf выявила повтор сообщения о гарантии при обычном возрождении после завершения выдачи. Баланс не меняется. Работа над 12.04 отложена до исправления.

Приёмка 40b1c5c выявила пропуск сводки, числа боссов и строки действий при возрождении, которое само решает исход выбора. Зависимая 12.04 на паузе.
