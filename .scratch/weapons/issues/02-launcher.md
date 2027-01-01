Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md)

# 02. Разбить группу камнемётом

[Спецификация](../spec.md) · [Сценарий 23](../spec.md#testing-decisions) · [Реестр №6, 152, 154, 158, 159](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Кого заденет один булыжник?

**Результат** — Один булыжник может поразить несколько врагов, сохраняя стены и союзников.

**Сценарий** — Изготовить по открытому рецепту из раздатчика, четырёх досок и двух железных слитков. Загрузить булыжник. Поставить у цели второго врага, третьего в трёх блоках, рядом игрока, стену и обычного моба.

**Зависимость** — Область попадания различает участников волны и обычных мобов.

## Критерии приёмки

- [x] **Логический сервер** — Внутри базы стреляет по ближайшему видимому противнику волны. Одно списание, урон по противникам волны в радиусе двух блоков без пробития стен.
- [x] **Данные для игроков** — Две ближние цели ранены, остальные целы, стена сохранена, заряд пуст.
- [x] Проверить все улучшения одного рецепта от 10/3 до 14/1,5 по таблице. Без цели и боеприпаса выстрела нет, загрузка до одной стопки.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Камнемёт `everdeep:stone_launcher` использует раздатчик, четыре доски и два железных слитка. Повышения редкости выполняются на самом предмете. Правила общих действий орудий перенесены в Weapon и общий вход Siege. Стрелы и булыжник разделены. Формат 15 хранит тип орудия и читает старый список турелей. При попадании применяется один бонус команды, сплошная преграда останавливает урон по области, блоки не меняются. Решения по [№6, 65–66, 126, 152–156, 158–159, 179, 210–211 и 214](../spec.md#камнемёт) предварительные.

Сценарий 23 для камнемёта проверен от установки и зарядки вторым игроком до сообщений обоим. Один булыжник ранил двоих. Противник за преградой, третий в трёх блоках, обычный моб и союзник целы. Проверены сфера включая границу, перепад высоты, выход области за дальность, пять пар расстояния и интервала, пустой заряд, отсутствие цели, стопка, обе руки, совместная установка, сохранение двух типов, восстановление старых миров и сценарий 39.

Прошли `./gradlew -q test --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Weapon*Test'` (37), `./gradlew -q test --tests '*Turret*Test' --tests '*Core*Test' --tests '*AutoDrill*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*Breach*Test' --tests '*Base*Test' --tests '*Golem*Test' --tests '*Gear*Test' --tests '*HandDrill*Test' --tests '*Weapon*Test' --tests '*Launcher*Test'` (462), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test'` (1101) и `./gradlew -q build` (1108, без пропусков). Сверены `build/libs/everdeep-0.1.0.jar`, версии, метаданные, точка входа, классы, ресурсы, 65 JSON и по 156 переводов. Через `javap -p -s -c` проверены регистрации, серверный тик, загрузка, урон и отображение. Через `javac -proc:none` и `java -ea` десериализованы 55 элементов модели с проверкой граней и UV.

Minecraft не запускался. Отдельно проверить в игре звук, след, видимость ударов по группе и размер списка на экране. Полёт снарядов и завершение волны — 09.03, отбойник — 09.04, сравнение предварительного урона 5 с игроком — 09.05. Открытие рецепта ограничит 12.05.

После FAIL для b544501 на стендах Boundary и Mixed через `javac -proc:none` и `java -ea` воспроизвели пропуск точки ровно в двух блоках и попытку выдачи редкости с боеприпасами турели для блока камнемёта. После исправления на координатах X 4,699 / 4,700 / 4,701 в сценарии накрыты 2 / 2 / 1 цели. При разных видах орудий возврата нет. Ограничения аварийной сверки описаны в [спецификации](../spec.md#камнемёт). Независимый пример формата 14 с двумя турелями получен из JAR 571b71f. Проверены координаты, редкость, заряды 60 и 23, срок 4098. Повторно прошли те же `./gradlew -q test` с фильтрами выше (44, 469 и 1108), `./gradlew -q build` (1115), проверка JAR. Minecraft не запускался.

После FAIL для b5d7653 у блока (3, 70, 3) две цели с переставленными X и Z нарушали приоритет UUID. В `./gradlew -q test --tests '*LauncherTest.swappingAxes*'` воспроизвели оба порядка. После уточнения сравнения прошли все четыре примера, включая две разные дальности. В стенде Tie (`javac -proc:none`, `java -ea`) итог в обоих порядках совпал. Повторно прошли `./gradlew -q test` с тремя фильтрами выше (48, 473 и 1112), `./gradlew -q build` (1119) и проверка JAR. Игру не запускали.

После FAIL для f3e598e в `./gradlew -q test --tests '*LauncherTest.aSphere*'` подтвердили два расхождения. Теперь проверяем границы сферы по обеим точкам в [спецификации](../spec.md#камнемёт). Все шесть примеров прошли. На стендах CrossBoundary, OppositeBoundary и Tie с обновлённым выводом расстояний (`javac -proc:none`, `java -ea`) с обеих сторон получены 2, 2 и 1 попадание, урон 5,5, заряды 63, 62 и 61, при равенстве сохраняется UUID. Прошли `./gradlew -q test` с тремя фильтрами выше (54, 479, 1118), `./gradlew -q build` (1125), проверка JAR. Minecraft не запускался.

## Comments

Проверка b544501 выявила промах на диагональной границе двух блоков. Также проверяем несовпадение вида орудия в данных осады и в чанке при восстановлении, в том числе в подготовке. 09.03 снова заблокирована, работа сохранена отдельно.

Проверка b5d7653 выявила расхождение при выборе между равноудалёнными целями с переставленными X и Z. Проверяем приоритет UUID при обоих порядках появления.

Проверка f3e598e показала, что расстояние между точками по разные стороны координаты 64 может округлиться сильнее, чем рассчитано от одной точки. Сравнить попадания при стрельбе с двух сторон.
