Status: resolved
Type: task
Blocked by: 01, [Снаряжение 04](../../expedition-gear/issues/04-hand-drill.md)

# 04. Совместить кольца горняка и старателя

[Спецификация](../spec.md) · [Сценарий 35](../spec.md#testing-decisions) · [Реестр №146, 148, 149, 151](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Когда закончится серия добычи?

**Результат** — Успешная добыча усиливает постоянный бонус, а перерыв снимает только серию.

**Сценарий** — Скрафтить оба кольца по открытым рецептам. Редкое кольцо горняка оставить в инвентаре, старателя в рюкзаке. Выполнить пять проходок, переложить и подождать пять активных секунд.

**Зависимость** — Нужны переносимые эффекты и результат одной проходки.

## Критерии приёмки

- [x] **Логический сервер** — Даёт 1/5 предела за действие киркой или буром с добычей хотя бы одного блока. За пустое действие шагов нет. Складывает проценты и применяет один раз к скорости с редкостью и чарами.
- [x] **Данные для игроков** — Для редких видны +30%, после первого шага +39%, на пике +75%, затем +30%. Для легендарных пик ×2,25. Сверить все ступени.
- [x] Перенос, смена мира и пауза не обрывают серию, выход или снятие обрывают. Проверить отсутствие ускорения у автоматического бура.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Логический сервер даёт один шаг за успешную добычу киркой или целую проходку ручным буром. Проверяет оба кольца в инвентаре и обеих сумках. Клиент получает свой суммарный процент при изменении, применяет его к прогрессу разрушения и показывает над индикатором кольца ветра. [Предварительные решения по №6, 146, 148, 149 и 151](../spec.md#серия-добычи) включают ингредиенты, зачарование ручного бура, порядок учёта действий и сброса серии. Доступ к рецептам ограничивает [12.06](../../permanent-rewards/issues/06-equipment.md).

В сценарии 35 с редкими кольцами проверены проходки зачарованным буром, включая частичную и пустую. Прибавка меняется от +30% через +39%, +48%, +57%, +66% до +75% и через 100 активных тиков без добычи возвращается к +30%. С двумя легендарными множитель на пике равен 2,25. Отдельно проверены все 25 сочетаний редкостей, продолжение при перекладке, переходе между мирами и паузе, снятие каждого кольца, выход, повторный вход, второй участник, сохранение длительности проходки автоматического бура, рецепты, улучшения и передача процента через кодек. До исправления замена обычного кольца старателя легендарным переносила шаги. Регрессионный тест подтвердил сброс.

`./gradlew -q test --tests '*Artifact*Test' --tests '*Bag*Test' --tests '*CreativePickupTest' --tests '*Jetpack*Test' --tests '*Observer*Test' --tests '*InventoryLossTest' --tests '*CoreStorageTest' --tests '*Defeat*Test' --tests '*RushTest' --tests '*WaveAdaptationTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*Mining*Test'` (479), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test'` (1014), `./gradlew -q build` (1021) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 51 JSON, совпадение 138 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

Через `javap -p -c -s` и `javap -v` сверены вызовы NeoForge 21.1.269, места обработчиков, порядок расчёта скорости с чарами, вызов после успешного разрушения, передача результата бура и регистрация сообщения. На изолированном стенде с JAR и подменой окружения через `javac -proc:none` и `java -ea` для пяти редкостей совпали процент владельца и прогноз скорости кирки и бура. Лопата осталась без прибавки, союзник не получал чужих сообщений. Проверены отсутствие повторного шага за квадрат, 99-й и 100-й активные тики, заморозка, другой мир, перенос на курсоре, повторное надевание в том же тике и регрессии остальных артефактов. Применение mixin в игре, анимация разрушения, наковальня, сеть и отрисовка остаются на игровую приёмку.
