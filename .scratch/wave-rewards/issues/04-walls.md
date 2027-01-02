Status: resolved
Type: task
Blocked by: 01, [Штурм 02](../../assault/issues/02-breach.md)

# 04. Усилить стоящие и новые укрепления

[Спецификация](../spec.md) · [Реестр №176, 178, 214](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Какие блоки выдержат больше ударов?

**Результат** — Выбранная награда усиливает отмеченные укрепления на территории базы.

**Сценарий** — До и после выбора +10% построить стены внутри базы. Рядом оставить природную и внешнюю преграды. Повторить выбор и штурм.

**Зависимость** — Награда меняет результат пролома.

## Критерии приёмки

- [x] **Логический сервер** — Увеличивает осадную прочность старых и новых отмеченных укреплений внутри. Две прибавки дают +20% от базы, округление вверх в конце. После поражения бонуса нет.
- [x] **Данные для игроков** — Трещины и момент пролома меняются только у соответствующих построек.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

При расчёте преграды логический сервер сверяет ID блока с отметкой в его чанке и положение относительно текущего ядра. Сумму процентов применяет к целой базовой прочности. Округление вверх — одно для всех прибавок. Расчёт используется при прокладке пути, проломе и обновлении трещин. Состояние осады и метки хранятся в существующих записях. Игроки получают штатные пакеты трещин. Обычная добыча не меняется.

Проверили голосование двух участников, старые и новые укрепления, точную границу, перенос отметки, смену материала, две половины двери, замену, разборку, исчезновение трещин после победы, сброс бонуса при поражении. Для камня первая модель дала 30, 33, 36 единиц и 6, 7, 8 ударов. После трёх атак оба игрока увидели стадию 4 вместо 5 только на усиленных блоках, в том числе после перезапуска. Укрепление изменило решение об обходе, повреждение вернуло противника к пролому. При двух наградах для базы 21 получилось 26, для обсидиана 240, неразрушаемый блок остался неуязвим. Решения по дробной твёрдости и переходу со старой записи предварительные, см. [спецификацию](../spec.md#осадная-прочность-построек).

Первый запуск `./gradlew -q test --tests '*WallRewardTest'` выявил отсутствие расчёта. Отдельно в `./gradlew -q test --tests '*WallRewardTest.firstModelDamage*'` воспроизвели потерю накопленного урона при загрузке прежней записи с выбранным усилением. Теперь остаток 18 из 33 сохраняется через две загрузки, после следующего удара остаётся 13. В повторном запуске все случаи прошли.

- `./gradlew -q test --tests '*WallRewardTest' --tests '*BreachTest' --tests '*SiegeWallsTest'` — 55.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Wall*Test' --tests '*Breach*Test' --tests '*Assault*Test' --tests '*Route*Test' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*BaseBoundaryTest' --tests '*Construction*Test' --tests '*Approach*Test' --tests '*Siege*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest'` — 386.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test' --tests '*Reward*Test' --tests '*Wave*Test' --tests '*TeamHealthTest' --tests '*Wall*Test'` — 1495.
- `./gradlew -q build` — проверено 1502, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 183 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы в Siege, Breach, WallBlocks.Loaded, SiegeData, SiegeWalls и WaveAssault. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Minecraft не запускался. Внешний вид трещин в игре и отображение у подключённых клиентов проверяются в 00.27–00.28.
