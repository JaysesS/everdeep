Status: resolved
Type: task
Blocked by: [Поражение 03](../../defeat/issues/03-last-defender.md), [Награды за волну 01](../../wave-rewards/issues/01-vote.md)

# 02. Выбрать постоянную награду даже при раннем поражении

[Спецификация](../spec.md) · [Сценарий 18](../spec.md#testing-decisions) · [Реестр №14, 27, 181, 182](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что получит команда без единой победы?

**Результат** — Даже до первой победы команда получает очки и может выбрать постоянное открытие.

**Сценарий** — Проиграть на первой волне. Отдельно завершить осады с 4, 5, 9 и 10 пройденными волнами. Сравнить единоличный выбор, ничью и отсутствие голосов.

**Зависимость** — На окончательном исходе применяется уже действующий выбор лидера и жеребьёвка.

## Критерии приёмки

- [x] **Логический сервер** — Каждый раз гарантирует 1 очко и один выбор. До пятой победы до двух разных предложений, с пятой до трёх, с десятой до четырёх. Вариант +2 очка всегда доступен.
- [x] **Данные для игроков** — По стартовому решению реестра выбирает команда онлайн. Все видят одинаковые варианты и одно общее начисление. При выборе очков раннее поражение даёт всего 3.
- [x] Предлагать из закрытых сначала рецепт турели, затем вариант скидки. Без лидера применить правила жеребьёвки награды за волну, без повторной выдачи.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

После полного поражения логический сервер гарантирует миру 1 очко и открывает общее голосование. Данные и итог доступны и без ядра. Срок, пересчёт голосов, начальный порядок и защита от повторов описаны в [спецификации](../spec.md#общий-выбор-при-поражении). Чтобы новую осаду нельзя было начать поверх незакрытого голосования, добавлена проверка перед установкой. Сценарии повторной установки теперь дожидаются итога через игровой таймер.

Проверены 0, 4, 5, 9, 10 побед, 3 общих очка при раннем поражении с выбором очков, один голос, ничья, отсутствие голосов, выход, повтор и смена голоса, доступ новичка, порядок турель и скидка, оба клиента, снимки до оповещений, чтение итогов и отказ от повторной выдачи. Параметры [первой модели](../../balance/spec.md#постоянные-награды) проверены отдельно от подсчёта голосов. В сценарии 19 разовые начисления остались 0, 2, 0, 2, гарантия добавляет 1 за каждое поражение.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*RewardDeliveryTest'` — 15.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 336.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1547, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены общая жеребьёвка, серверный таймер и голос, хранение и выдача данных для экрана. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Канал голосования версии 4 требует одинаковых сборок. Кодеки проверены в памяти, Minecraft и сетевое соединение не запускались. Последовательные награды и восстановление нескольких выборов в 12.03–04, применение открытий в 12.05–07.

**Исправление после приёмки a4727f8.** Тестами воспроизвели открытие уже закрывающегося выбора при входе, повтор гарантии и сброс Esc при возрождении, потерю следующих голосов после отклонения клика при временном режиме зрителя. Изменены порядок пересчёта и доставка, при возврате допуска пропущенные номера не мешают более поздним голосам. Расширена сверка обоих получателей при одном голосе, ничьей и отсутствии голосов, проверены кнопки зрителя и перенос старой скидки без новой выдачи.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*RewardDeliveryTest' --tests '*OrdinaryDeathTest' --tests '*RewardInputTest' --tests '*RewardChoiceTest'` — 39.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 341.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1552, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены пересчёт до объявления, доставка, режим зрителя и проверка номеров в Siege, SiegeDisplay, SiegeData и PermanentRewards. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

**Исправление после приёмки 14c4e50.** Воспроизведены и исправлены смена решающего голоса до следующего тика, отсутствие кнопок при возврате за 19 тиков до конца, лишние кнопки при отменённом восстановлении режима и потеря Esc. Пересчёт по полному составу и сверка кнопок выполняются сразу при смене режима и после возврата, включая отмену восстановления. Закрытие по Esc действует до нового объявления. При проверке жеребьёвки и итога сверяем фактическую ширину предложения и баланс до голосования.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*RewardDeliveryTest' --tests '*OrdinaryDeathTest' --tests '*RewardInputTest' --tests '*RewardChoiceTest' --tests '*WaitingModeTest'` — 43.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 345.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1556, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы при смене режима и переносе, обработка обновления в Siege, WaitingMode, SiegePlayers, SiegeData и RewardInput. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

**Исправление после приёмки c9cf698.** Воспроизведена смена состава при повторной попытке восстановить режим внутри показа итогов при входе и обычном возрождении. Сервер сверяет состояние и режим до подсчёта. Отдельное уведомление о предыдущем поражении содержит тот же итог без повторной смены режима. Проверили отмену и успешную попытку при следующем входе, неизменность решающего голоса, одинаковые данные о поражении у ожидавшего, союзника и добытчика.

- `./gradlew -q test --tests '*PermanentRewardTest' --tests '*RewardDeliveryTest' --tests '*OrdinaryDeathTest' --tests '*RewardInputTest' --tests '*RewardChoiceTest' --tests '*WaitingModeTest' --tests '*AdmissionTest' --tests '*OfflineAllyTest' --tests '*MiningRecoveryTest'` — 65.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Siege*Test' --tests '*Pause*Test' --tests '*FirstBossTest' --tests '*Income*Test' --tests '*Admission*Test' --tests '*Defeat*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*InventoryLossTest'` — 348.
- `./gradlew -q test --tests '*Core*Test' --tests '*Shop*Test' --tests '*Mining*Test' --tests '*Expedition*Test' --tests '*AutoDrill*Test' --tests '*Wave*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*Observer*Test' --tests '*RushTest' --tests '*CountdownTest'` — 441.
- `./gradlew -q build` — проверено 1559, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 195 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены порядок восстановления и показа в Siege, Participant.Notice, SiegePlayers и SiegeDisplay. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

## Comments

Приёмка a4727f8 обнаружила, что при входе уже голосовавшего до немедленного итога приходят устаревшие кнопки. При обычном возрождении повторно объявляется гарантия и сбрасывается закрытие экрана. Зависимые 12.03, 12.05–07 ждут исправления.

Повторная приёмка 14c4e50 выявила расхождение кнопок и допуска при смене режима, несвоевременный итог и потерю Esc. Зависимые задачи ждут исправления.

Приёмка c9cf698 выявила смену режима во время повторного показа итога после подсчёта по старому составу. Воспроизвести на входе и возрождении. Зависимые 12.03 и 12.05–07 ждут.
