Status: resolved
Type: task
Blocked by: 03

# 04. Провести бой с первым боссом Everdeep

[Спецификация](../spec.md) · [Сценарий 4](../spec.md#testing-decisions) · [Реестр №100, 101, 105](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как защитнику распознать и пережить атаку босса?

**Результат** — Игроки сражаются с отдельным боссом Everdeep и узнают его атаку.

**Сценарий** — Воспроизвести появление на 10 и 20, подход двух защитников на разных расстояниях, атаку и гибель босса до конца зачистки.

**Зависимость** — Проверяется выход отдельного босса на десятой волне.

## Критерии приёмки

- [x] **Логический сервер** — Реализует отдельного противника с собственной атакой. Сравнить с ориентиром из баланса — вчетверо больше здоровья, чем у рядового, и отталкивание ближайших каждые 10 секунд. После гибели атаки прекращаются, оставшиеся враги продолжают бой.
- [x] **Данные для игроков** — Облик, способ и направление появления соответствуют объявлению. Видны цель и последствия атаки.
- [x] В рамках проектирования босса зафиксировать и проверить фактическую атаку, особое появление и поведение при повторении расписания. №100, 101, 105 отложены до этого сравнения, пример не утверждает их параметры.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

По №100, 101 и 105 выбрали предварительное поведение осадного голема. Он выходит первым из объявленного портала в снопе искр. Здоровье 80 и ударная волна каждые 200 активных тиков совпадают с ориентиром четырёх рядовых по 20 и интервала 10 секунд. За секунду до удара видны область и предупреждение. При ударе заново проверяем видимость и дальность, отталкиваем живых защитников в пределах 5 блоков от центра наружу с силой 1,2. Вблизи голем также атакует врукопашную. После его гибели остаётся зачистка. Параметры, обоснование и повторные встречи записаны в спецификации и балансе. Обновлены карта и реестр, проверены суммы всех 230 номеров.

Проверили две волны с двумя защитниками, объявленный выход и первый противник, цель на границе радиуса и за ним по высоте, укрытие, отход, появление новой цели, две одновременные цели и совпадение координат по горизонтали. Нет удара от рядового, по наблюдателю или гостю, повтора за один тик и атак погибшего босса. Сверены сигналы для обоих игроков, пауза за тик до удара, ручное продолжение, перезапуск после удара, смерть голема при живом сопровождении, победа после зачистки и потеря базы. Формат 6 сохраняет атакующего и ход цикла, в формате 5 отсчёт начинается с опознания сущности в составе объявленной волны. Защиту от записи неизвестной версии проверили на формате 7. При временной замене периода на 12 секунд, предупреждения на 30 тиков и радиуса на 4 в `./gradlew -q test --tests '*GolemCombatTest'` упал только пример первой модели. Исходные параметры возвращены.

`./gradlew -q test --tests '*WaveScheduleTest' --tests '*WaveRosterTest' --tests '*InvasionPortalTest' --tests '*CountdownTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*SiegeSaveTest' --tests '*SiegeDisplayTest' --tests '*CoreAttackTest' --tests '*PauseTest'` (157), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest'` (366), `./gradlew -q build` (377) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 81 ключа переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Проверены классы голема и атаки, модель, текстура и переводы. Без запуска игры проверены решения сервера, сообщения и направления толчков. На игровой приёмке остаются физическое движение с сопротивлением, видимость частиц и синхронизация клиентов.

После FAIL для e57d34d воспроизвели три сбоя в 11 проверках GolemCombatTest. Удар срывался на первом активном тике при двух вариантах отката времени. Ремонт союзником в момент предупреждения скрывал его. При загрузке теперь ограничиваем последнюю отметку временем мира, сохраняя число прошедших тиков. Сохраняем адресатов до удара и при обновлении сводки показываем им предупреждение и здоровье ядра. Проверили паузу и возобновление, отставание, совпадение и опережение часов, доставку и направление толчка, отсутствие толчка при предупреждении. Выбор живых целей и исключение творческого режима и зрителей проверяем в пакете siege, в том числе при смене режима перед ударом. Все 14 проверок GolemCombatTest прошли.

`./gradlew -q test --tests '*WaveScheduleTest' --tests '*WaveRosterTest' --tests '*InvasionPortalTest' --tests '*CountdownTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*SiegeSaveTest' --tests '*SiegeDisplayTest' --tests '*CoreAttackTest' --tests '*PauseTest' --tests '*CoreRepairTest' --tests '*SiegePauseTest'` (172), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest'` (374), `./gradlew -q build` (385) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 81 ключа переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Вызовы обработчиков в мире, частицы при появлении и движение после удара остаются для игровой приёмки.

## Comments

Независимая приёмка e57d34d обнаружила задержку при откате игрового времени после сбоя и потерю предупреждения в строке действий при ремонте ядра. Проверяем восстановление, смену режима и одновременные действия через границу механики и серверную доставку. 05.05 отложена, 00.14 и 00.24 заблокированы.
