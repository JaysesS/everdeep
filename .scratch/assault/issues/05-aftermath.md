Status: resolved
Type: task
Blocked by: 02, [Цикл осады 03](../../siege-cycle/issues/03-clear.md)

# 05. Сохранить пролом и подобрать содержимое сундука

[Спецификация](../spec.md) · [Сценарий 9](../spec.md#testing-decisions) · [Реестр №29, 126](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что останется после прорыва?

**Результат** — После победы игрок ремонтирует только утраченные участки и может спасти выпавшие запасы.

**Сценарий** — Повредить стену, разрушить соседний блок, природную преграду и сундук. Подобрать часть содержимого и победить.

**Зависимость** — Сравниваются результат разрушения и состояние после победы.

## Критерии приёмки

- [x] **Логический сервер** — Восстанавливает всю осадную прочность уцелевшего, оставляет проломы без возврата блоков. Содержимое обычного сундука выпадает один раз на месте, материалы ядра не выпадают.
- [x] **Данные для игроков** — Трещины исчезли, пролом открыт, остаток вещей можно подобрать. Повтор исхода не создаёт копии.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 9 использует существующие пролом и завершение боя. К победе целая часть стены возвращается с 25 до 30 единиц прочности, оба защитника получают снятие трещин, доски и руда исчезают без добычи. Двое бьют один сундук. Подбор разрешён первому защитнику до победы и второму после. Повторные удары, исход и загрузка сохранения осады не добавляют вещей. Семь единиц железного сырья в ядре переживают победу, при поражении пропадают. [Обычные хранилища и исключения](../spec.md#проломы-и-разрушение-блоков) описаны в спецификации.

Сверены исходники 1.21.1 из локального архива через `unzip -p` для Level, LevelChunk, ChestBlock, BarrelBlock, HopperBlock, Containers и ShulkerBoxBlock. При удалении сундука содержимое обрабатывает обычный onRemove, сам блок не выдаётся. Воспроизведено отсутствие обращения к слотам шалкерового ящика до исправления. Для него после успешного удаления один раз вызывается Containers.dropContents. При отказе в удалении слоты не затрагиваются. Обычная добыча и удаление базы при поражении не менялись.

В тесте мир моделирует выпадение из обычного сундука и подбор, проверены ограничение подбора, команды удаления, обращения к слотам ящика, пакеты трещин, уведомления и NBT осады. Фактическое появление и подбор предметов в Minecraft остаются для игровой приёмки. Через `javap -p -c` проверены вызовы разрушения, выпадения, завершения боя, снятия трещин и сохранения.

`./gradlew -q test --tests '*AftermathTest' --tests '*SiegeWallsTest' --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*ClearanceTest' --tests '*StorageRemovalTest' --tests '*CoreStorageTest' --tests '*BaseBoundaryTest'` (81), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest'` (635), `./gradlew -q build` (646) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После FAIL для 51dfb0f проверка восстановления сравнивает прочность с исходной и не зависит от заданных первой моделью остатка, числа ударов и стадии трещин. Снятие трещин и очистка противников при исходе проходят через тот же обработчик SiegeData.finishBattle, который использует сервер. Проверены координаты и однократный перенос трёх вещей ящика на границе с миром, подбор после загрузки обращается к загруженной осаде. В изолированных копиях через `javac -proc:none` и `java` с JUnit Launcher до исправления отключение снятия трещин и замена выпадения чтением размера сохраняли три успешных проверки, изменение урона с 5 на 6 ломало проверку. После правки первые два изменения дают две ошибки в проверках, при уроне 6 проходят все три. В поставке урон остаётся 5. Повторены обе команды `./gradlew -q test` выше (81 и 635), `./gradlew -q build` (646), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 85 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

По результатам проверки 51dfb0f сценарий 9 зависел от чисел первой модели, сам снимал трещины, проверял только размер пустого ящика и обращался к прежней осаде при подборе после загрузки. До повторной приёмки заблокирована 00.21.
