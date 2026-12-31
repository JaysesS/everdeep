Status: resolved
Type: task
Blocked by: 10

# 11. Восстановить тягу на опоре

[Спецификация](../spec.md) · [Сценарий 47](../spec.md#testing-decisions) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Поможет ли смена мира пополнить заряд?

**Результат** — Игрок может распределить тягу между включениями и восстановить запас после посадки.

**Сценарий** — Прервать подъём, снять вещь, пройти портал, перезайти, затем израсходовать остаток и приземлиться.

**Зависимость** — Сравнивается запас надетого джетпака после полёта.

## Критерии приёмки

- [x] **Логический сервер** — Хранит заряд на предмете. В воздухе, при переходе и без экипировки не пополняет. На опоре у надетого восстанавливает секунду за две, до полного за 8/10/12/14/16 секунд.
- [x] **Данные для игроков** — После входа виден прежний остаток. С нуля подъём невозможен до восстановления.
- [x] Сопоставить глубины 15/18/20/22/30 и 30/36/40/45/60 с доступным подъёмом. Из второй серии без посадки выбираются только эпический и легендарный.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В [первой модели](../spec.md#джетпак) за два активных тика на опоре надетый джетпак восстанавливает 0,05 секунды тяги. Расход и первый из двух тиков сохраняются на предмете. Старые предметы без второго компонента начинают без дробного остатка. Снятая вещь, пауза, воздух и переход заряд не дают. При открытом стороннем меню владелец получает обновление слота нагрудника отдельно. Время надетого джетпака видно на экране и в подсказке.

Сценарий 47. С нулём и после одного тика взлететь нельзя, после двух появляется ровно один шаг. Проверены возврат после остановки, смена экземпляров и соединения, портал в обе стороны, NBT компонентов, отображение 0,05 секунды после чтения, улучшение без потери прогресса. За 8/10/12/14/16 секунд зарядка завершается. На сплошном камне за 15 минут получены глубины 15/18/20/22/30, отовсюду хватает тяги. За 30 минут получены 30/36/40/45/60. Эпический и легендарный выходят с запасом на 4 блока, остальным нужна посадка.

Проверки `./gradlew -q test --tests '*scenario47*'` (18) и `./gradlew -q test --tests '*Jetpack*Test' --tests '*Admission*Test' --tests '*SiegePauseTest' --tests '*CreativePickupTest' --tests '*LavaCool*Test' --tests '*Bag*Test' --tests '*ExpeditionTest' --tests '*Mining*Test' --tests '*Defeat*Test' --tests '*AutoDrill*Test'` (246), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test'` (902), `./gradlew -q build` (909) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 36 JSON, совпадение 120 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Через `javap -p -c -s` и исходники NeoForge 21.1.269 сверены серверный тик, данные предмета, поиск опоры и обновление слота. В изолированной проверке JAR с подменой окружения (`javac -proc:none`, `java -ea`) проверены край плиты, стена, отрыв от опоры, ожидание переходов, обновление слота 38 при открытом меню, все пять сроков и повторные включения. Реальные столкновения, загрузку инвентаря и показ в игре проверяем при финальной приёмке.

После приёмки 29fbf99 сценарий вылазки перенесён из ExpeditionTest в JetpackJourneyTest. Теперь экипированный предмет проходит два перехода в шахту и один обратно через Siege.useGate. Пока выход загружается, серверный тик читает запрос этого игрока из очереди. Отдельно проверены подтверждение переноса, остаток 0,15 с, снятие, возврат после повторного входа и дозарядка. Запись и чтение идут через JetpackItem.save и read. Для NBT используются компоненты мода с локальными индексами вместо реестра. Старый предмет без доли тика загружен и дозаряжен, при улучшении сохраняется начатый шаг. Сценарий 47 прошёл 19 проверок. В изолированных копиях через `javac -proc:none` и JUnit Launcher принудительный пропуск записи или чтения доли ломает по три теста из девяти, игнорирование очереди переходов ломает один. Контрольная копия прошла все девять. Повторный запуск `java -ea` со стендом прошёл. Повторены профильная и смежная команды `./gradlew -q test` выше (247 и 903), `./gradlew -q build` (910), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 36 JSON, совпадение 120 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

При проверке 29fbf99 две копии с отключённой записью доли заряда и с пропуском ожидания перехода прошли 23 теста JetpackResourcesTest и ExpeditionTest. Изолированная проверка JAR охватывает оба случая, постоянные проверки нужно провести через рабочие методы компонентов и тик с реальным состоянием перехода. До исправления дальнейшая разработка приостановлена.
