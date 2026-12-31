Status: resolved
Type: task
Blocked by: [Цикл осады 01](../../siege-cycle/issues/01-countdown.md)

# 01. Объявить и вывести рядовых по бюджету сложности

[Спецификация](../spec.md) · [Сценарий 4](../spec.md#testing-decisions) · [Реестр №4, 10, 32, 96–98, 223](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Совпадёт ли нападение с объявлением при смене команды?

**Результат** — Число участников при объявлении определяет доступную силу нападения.

**Сценарий** — Сформировать первую волну на одного и двоих с заданными случайными результатами, затем добавить игрока и перезагрузить мир.

**Зависимость** — Состав фиксируется при объявлении подготовки.

## Критерии приёмки

- [x] **Логический сервер** — Расходует (номер + 3) × (число допущенных онлайн + 1) очков. В примере 8 и 12 рядовых по одному очку. Зомби, скелеты и пауки волны отличимы от обычных мобов тех же видов.
- [x] **Данные для игроков** — Объявленные виды и численность совпадают с появившимися. Вход и загрузка не меняют выбор.
- [x] Повторить на поздней волне, одинаковые типы допустимы. Нельзя превысить бюджет или считать неизрасходованные очки убитыми врагами.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Для рядового состава сценария 4 сервер тратит по одному очку на зомби, скелета или паука с равными весами по №97. Вид и номер волны видны при наведении, скелеты получают луки. У обычных мобов остаются их имена и поведение. Сервер использует сохранённые группы и UUID вышедших врагов. Перезагрузка не повторяет жеребьёвку. Предварительные решения и ограничения по №4, 10, 32, 74, 96–98 и 223 записаны в спецификации. Портал, расписание боссов и адаптация к лаве остаются в 05.02, 05.03 и 05.05.

Проверены индивидуальные объявления при одном и двух допущенных в разных измерениях, зрителе и позднем входе, 8 и 12 противников, сохранение и загрузка, совпадение видов и численности с выходом, неподходящая точка, 102 паука на волне 48, гибель постороннего и повторное событие гибели. После выбора награды в загруженном мире для двух игроков на второй волне выбраны 15 скелетов. Названия проверены по ключам перевода, фактическое отображение и поведение мобов в мире остаются для игровой приёмки.

`./gradlew -q test --tests '*WaveRosterTest' --tests '*CountdownTest'` (19), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest'` (298), `./gradlew -q build` (331) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 72 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После FAIL для 5dcdd1c сверка подтвердила пробелы в проверках и неявный выбор зомби в конструкторах. В игровых правилах и загрузчике источник выбора теперь обязателен. Предопределённый выбор вынесен в TestWaves тестового дерева, без изменений условий прежних сценариев. Миграция формата 1 явно читает прежний пример с зомби и проверена без жеребьёвки.

Отделили расчёты 8, 12, 15, 102 и 153 очков от сценариев через Siege. На волнах 1 и 48 при одном и двух допущенных сверяем именно объявления до и после позднего входа и загрузки для каждого игрока, весь выход по порядку, отказ в выходе, повторную гибель, постороннего моба и победу. Вариант на 48-й начинается на выборе награды после 47-й. Во время выбора шахта закрыта, поэтому второго участника считаем в Крае, а позднего подключаем в шахте при подготовке. Состав из одних пауков и новый подбор скелетов после голосования проверяются независимо от количества. `./gradlew -q test --tests '*WaveRosterTest' --tests '*CountdownTest'` (26), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest'` (326), `./gradlew -q build` (338) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 72 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После FAIL для 6834ad6 временно заменили переданный выбор в конструкторе SiegeData на постоянный ноль. До исправления проверки все 26 профильных тестов проходили с подменой. Теперь численные примеры сравнивают группы из фактического объявления после установки или выбора награды. С той же подменой два теста первой волны упали, зафиксировав 0 выборов вместо 8 и 12. Подмена снята, `git diff --exit-code -- src/main` подтвердил отсутствие изменений рабочего кода. Сценарии позднего входа и восстановления по-прежнему проверяются отдельно. `./gradlew -q test --tests '*WaveRosterTest' --tests '*CountdownTest'` (26), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest'` (326), `./gradlew -q build` (338) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 72 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

## Comments

После приёмки 5dcdd1c повторить поздний вход, загрузку и сверку объявлений с выходом для каждого участника на поздней волне. Отделить численные примеры от игровых правил и передать тестовый выбор извне. Работу по 05.02 отложили. Зависимые 05.02, 05.03, 05.05, 05.06, 06.01, 06.02, 09.01, 10.01 и 14.01 не закрыты.

После приёмки 6834ad6 проверяем, заметят ли тесты подмену переданного выбора при установке ядра. Численный пример нужно провести через фактическое объявление, отдельно от проверки входа и загрузки. Зависимые 05.02, 05.03, 05.05, 05.06, 06.01, 06.02, 09.01, 10.01 и 14.01 ещё не закрыты.
