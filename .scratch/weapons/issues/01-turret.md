Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md)

# 01. Защитить подход арбалетной турелью

[Спецификация](../spec.md) · [Сценарий 39](../spec.md#testing-decisions) · [Реестр №6, 152–156, 158, 159](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — На кого уйдёт последняя стрела?

**Результат** — Турель расходует стрелы только на видимых противников волны.

**Сценарий** — С открытым рецептом собрать турель из арбалета, четырёх досок и двух железных слитков. Зарядить вручную одной стрелой. Перед видимым противником волны поставить обычного моба.

**Зависимость** — Цель должна отличаться от обычного моба того же вида.

## Критерии приёмки

- [x] **Логический сервер** — Внутри базы выбирает ближайшего видимого противника волны, при равенстве стабильно. Одна стрела, одно попадание. Без стрел, за границей и без цели выстрела нет.
- [x] **Данные для игроков** — Видны выбранная цель, её здоровье, пустой заряд и дальность. Обычный моб цел.
- [x] Одним открытием доступны пять ступеней улучшения. Проверить пары дальности и интервала от 12/1,5 до 20/0,75 по таблице, максимум одну стопку и отсутствие отдельной квоты орудий.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Одна арбалетная турель из арбалета, четырёх досок и двух слитков железа. Предмет и блок имеют ID `everdeep:crossbow_turret`. Улучшение готовой вещи использует действующие компоненты редкости и общий рецепт. На сервере проверяются размещение, загрузка, цель и момент выстрела. При разборке в выживании возвращается предмет той же ступени, при проломе остаются только стрелы. Сохранение формата 14 могло получить более ранние часы мира, поэтому до следующего выстрела ждём не дольше полного интервала. Предыдущий формат загружается без орудий.

В сценарии 39 последний заряд ушёл на видимого противника волны за обычным мобом. У обычного здоровье сохранилось. Участники рядом получают имя, здоровье цели после удара, пустой заряд и дальность. Проверены пять пар из таблицы, стена, частичное перекрытие, ничья, пропавшая цель, две стреляющие установки с наградой команды, 129 установок без квоты, граница 32, поздний вход, две руки и два игрока на последних пяти местах, пауза, NBT, демонтаж, победа, новая волна и потеря базы. Решения по [№6, 65–66, 93, 121–122, 126, 152–156, 158–159, 179, 210–211, 214](../spec.md#арбалетная-турель) предварительные. Базовые 6 урона сверить с игроком в 09.05.

Прошли `./gradlew -q test --tests '*Turret*Test'` (21), `./gradlew -q test --tests '*Turret*Test' --tests '*Core*Test' --tests '*AutoDrill*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*Breach*Test' --tests '*Base*Test' --tests '*Golem*Test' --tests '*Gear*Test' --tests '*HandDrill*Test'` (446), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test'` (1085) и `./gradlew -q build` (1092, без пропусков). Проверены `build/libs/everdeep-0.1.0.jar`, версии, метаданные, точка входа, классы, отсутствие клиентских и игровых зависимостей в правилах, ресурсы, 60 JSON и по 148 ключей переводов. Через `javap -p -s -c` сверены подключение к серверному тику, взаимодействие, урон, теги и уведомления с NeoForge 21.1.269. Отдельно через `javac -proc:none` и `java -ea` десериализованы 37 элементов модели и проверены их грани и UV. Тип урона сверен с полями кодека по исходникам, полная загрузка реестров требует игровой проверки.

Minecraft не запускался. Оценить в игре модель, линию огня, звук, читаемость HUD и синхронизацию у двух игроков на финальной приёмке. Сейчас выстрел разрешается сразу по выбранной цели. Полёт и первый контакт входят в 09.03. Базовый рецепт пока открыт для проверки до 12.05, технологии относятся к 13.03–13.05.

После FAIL для 45cfcfc воспроизвели выстрел сквозь верх столба забора. Через `javac -proc:none` и `java -ea` проверка CheckVisibility на предыдущем JAR дала видимую цель при пересечении формы в точке (3.375, 71.2484375, 0.5). На исправленном JAR линия перекрыта. Проверяем также просвет сверху и выступ сбоку. Добавили выбор между двумя видимыми целями на разной дистанции, передачу реального результата выстрела после защиты на расстоянии до 32 блоков включительно и отказ за границей. Игровая логика определяет выдачу при демонтаже и проломе, включая повторное событие, творческий режим и отказ мира. Повторно прошли `./gradlew -q test --tests '*Turret*Test'` (24), те же фильтры выше (449 и 1088), `./gradlew -q build` (1095), сверка JAR, ресурсов и версий. Игра не запускалась.

## Comments

Проверка 45cfcfc воспроизвела выстрел через выступающую над своей клеткой часть забора. Нужно учесть формы соседей и закрепить проверку доставки результата игрокам у границы видимости. 09.03 снова заблокирована, 09.02 отложена.
