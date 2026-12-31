Status: resolved
Type: task
Blocked by: 03, [Поражение 05](../../defeat/issues/05-reset-base.md)

# 06. Перейти ров по мосту моба-строителя

[Спецификация](../spec.md) · [Сценарий 10](../spec.md#testing-decisions) · [Реестр №111–115](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — С какой волны противник сможет построить переход?

**Результат** — Построенные противником переходы влияют на следующую волну до ручного разбора или потери базы.

**Сценарий** — При одном рве и заданном выборе сравнить волны 5 и 6. После моста и лестницы победить, разобрать лестницу, затем проиграть.

**Зависимость** — Строитель сравнивает маршруты, его постройки удаляются при сносе базы.

## Критерии приёмки

- [x] **Логический сервер** — Только с шестой волны допускает роль для уже оплаченного рядового, в модели одного зомби при наличии. Строит у ближайшей преграды при выигрыше времени в пределах запаса.
- [x] **Данные для игроков** — Роль отражена в объявлении. После победы видны обе постройки, после ручного разбора без добычи только мост, после поражения нет и его.
- [x] Проверить отсутствие кандидата, исчерпание запаса и более быстрый обход без создания лишнего врага.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

С шестой волны роль появляется у одного оплаченного рядового зомби при наличии. Объявление, подпись, UUID после выхода и остаток запаса переживают загрузку. Правила выбора [предварительные по №111–115](../spec.md#мост-и-лестница). Мост или лестницу возводим только при выигрыше у обхода и пролома, максимум три опоры за приказ из шести. После победы они сохраняются. Ручной разбор снимает отметку, блока в добыче нет. Поражение удаляет также опоры за границей базы, включая поставленные в последний тик.

Проверены волны 5 и 6 при одном рве, отсутствие кандидата и лишнего врага, огнестойкость в составе, обязательный противник, смерть, пауза, повтор, частичная установка, исчерпание, ничья, слабые ворота, короткий обход, низкий потолок, выход к берегу и на стену. В серверном сценарии проверены узлы навигации, сохранение, ответы обоим защитникам после победы, разбор, замена своей постройкой и поражение на следующей волне. Уровень и навигация подставные. Через `javap -p -c` проверены в JAR вызовы выбора, постройки и движения, регистрации блока без добычи, обновления мира и снятия отметки. Фактическое движение, отсутствие предметов при разборе и видимость в мире остаются для игровой приёмки.

`./gradlew -q test --tests '*BreachTest' --tests '*BreachSaveTest' --tests '*SiegeWallsTest' --tests '*Assault*Test' --tests '*CoreAttackTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*Builder*Test' --tests '*Wave*Test' --tests '*BaseBoundaryTest' --tests '*ResetBaseTest' --tests '*ResumeReserveTest'` (287), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest'` (653), `./gradlew -q build` (664) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 17 JSON, совпадение 87 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался.

После замечаний к 859c18f воспроизвели пропуск низкого потолка над ступенью и три пропуска слабых ворот у рва шириной 2–3 блока. Оценка пролома охватывает все ряды рва. Планирование и повторная проверка каждого предстоящего прыжка применяют общее правило просвета. В сценарии 10 опоры замещают лаву с проверкой класса LiquidBlock через серверное правило, соседняя лава остаётся. Числа бюджета проверены отдельно. Повторены обе команды `./gradlew -q test` выше (296 и 662), `./gradlew -q build` (673), ошибок и пропусков нет. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 17 JSON, совпадение 87 ключей переводов, отсутствие тестовых NBT, вызовы сервера через `javap -p -c` и `git diff --check`. Minecraft не запускался.

## Comments

При проверке 859c18f обнаружен пропуск повторной проверки места для прыжка, если игрок опустил потолок над уже поставленной ступенью. Проверить начало, промежуточную ступень и оставшийся путь после перехода к следующему узлу.
