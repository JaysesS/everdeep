Status: resolved
Type: task
Blocked by: 01

# 02. Защититься от стрел, огня и лавы

[Спецификация](../spec.md) · [Сценарий 33](../spec.md#testing-decisions) · [Реестр №41, 146, 150](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Меняет ли оберег урон от чужого источника?

**Результат** — Обереги снижают урон только от заявленных источников и действуют вместе.

**Сценарий** — С открытыми рецептами собрать огненный оберег и оберег лучника. Сравнить стрелу, огонь, лаву и падение с каждым, обоими и без них при одинаковой броне.

**Зависимость** — Используется единый учёт носимых артефактов.

## Критерии приёмки

- [x] **Логический сервер** — В первой модели снижает остаток после обычной защиты на 15/25/40/55/75% только для соответствующих источников. Падение не меняется.
- [x] **Данные для игроков** — Видны вид, редкость, источник защиты и фактическая потеря здоровья без штрафов.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 33 проверен через Siege и событие урона. Оберег лучника действует на прямое попадание стрелы, огненный оберег — на огонь и лаву. Редкости от обычной до легендарной по [первой модели](../../balance/spec.md#артефакты) оставляют из 10 единиц после обычной защиты 8,5 / 7,5 / 6 / 4,5 / 2,5. Дополнительного уменьшения при одновременном ношении нет. Трезубец, падение и союзник без оберегов получают исходный урон. Легендарное перо по-прежнему полностью защищает от падения. Проверены отдельное попадание и последующее горение, одинаковый результат для лавы с тегом огня и без, перенос между сумками, в руки и инвентарь, отказ от второго экземпляра.

Оба предмета используют сохранение редкости и перенос из 08.01. Переводы и подсказки указывают вид, редкость, источник и процент. Изменение здоровья отражается штатными сердцами. Для известного рецепта предварительно приняты осколок аметиста, золотой самородок, нить и `minecraft:magma_cream` либо `minecraft:arrow`. Проверены рецепты, модели, иконки и четыре улучшения. Постоянное открытие и ограничение доступа — [12.06](../../permanent-rewards/issues/06-equipment.md).

`./gradlew -q test --tests '*Artifact*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*Jetpack*Test' --tests '*Observer*Test' --tests '*InventoryLossTest' --tests '*CoreStorageTest' --tests '*Defeat*Test'` (201), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test'` (961), `./gradlew -q build` (968) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 44 JSON, совпадение 130 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

На собранном JAR командами `javap -p -c -s` и `javap -v` сверены подключение события, порядок защиты и разделение сторон. В ресурсах игры проверены теги огня и падения. На изолированном стенде с подменой окружения `javac -proc:none` и `java -ea` проверены 20 сочетаний оберегов и редкостей, пять источников, отдельный участник, отказы и регрессии пера (90 сочетаний).

После приёмки 191d1bc отделены проверки сочетаний, серверного события и подсказок от проверки процентов первой модели. Урон с двумя оберегами и пером сравниваем с каждым оберегом отдельно. Проверяем все источники и у союзника без оберегов. В изолированной копии через `javac -proc:none` и JUnit Launcher изменены только проценты четырёх редкостей (15 → 16, 40 → 41, 55 → 53, 75 → 79). До правок обе проверки поведения прерывались. После правок проходят обе, а табличная проверка первой модели по-прежнему ловит все четыре отклонения. С исходным балансом повторены команды выше, 201 профильный тест, 961 смежный и 968 при полной сборке без ошибок и пропусков. JAR 0.1.0 проверен и совпадает с 191d1bc по SHA-256. `git diff --check` прошёл, Minecraft не запускался.

## Comments

Проверка 191d1bc показала зависимость двух проверок правил от процентов первой модели. В отдельной копии после смены процентов тесты прерывались до проверки дубликата и пера. Работа над 08.03 сохранена отдельно.
