Status: resolved
Type: task
Blocked by: 01, [Поражение 02](../../defeat/issues/02-observer.md), [Цикл осады 04](../../siege-cycle/issues/04-pause.md)

# 02. Сохранить право голоса при возвращении

[Спецификация](../spec.md) · [Сценарий 24](../spec.md#testing-decisions) · [Реестр №80, 168–173](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как посчитать голоса при выходе и смене решения?

**Результат** — Участник завершённой волны может восстановить и изменить свой голос до закрытия выбора.

**Сценарий** — Вернувшийся наблюдатель меняет голос и выходит до ответа союзника. Входит снова. Оставить одного новичка без права голоса. Отдельно поставить на паузу.

**Зависимость** — Проверяются состав голосующих после возвращения и остановка выбора при паузе.

## Критерии приёмки

- [x] **Логический сервер** — Учитывает только участников завершённой волны онлайн, по одному изменяемому голосу. После входа учитывает последний. Пустой список не закрывает выбор досрочно.
- [x] **Данные для игроков** — Новичок не голосует. На паузе время сохранено до команды участника с правом голоса, вне паузы при нуле голосов действует жеребьёвка.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В сценариях 13 и 24 вернувшийся наблюдатель голосует за ядро, затем за сердце, выходит до ответа союзника и возвращается. После входа у него одно выделение, а у союзника в Нижнем мире его собственный выбор. Срок общий. Без вернувшегося его голос не влияет на подсчёт. Новичок в Крае видит этап и итог, но не получает кнопок выбора. Состав и порядок проверки описаны в [спецификации](../spec.md#голосования).

Воспроизведены и исправлены три ошибки. Когда после выхода все присутствующие участники уже проголосовали, сервер подводит итог немедленно, до повторного нажатия. При продолжении с таким составом также сразу выдаёт результат. До завершения обязательного переноса участник не получает ссылку и не может продолжить уже открытый выбор. Наконец, повтор старого нажатия после смены решения и перезагрузки больше не заменяет новый голос. Пакеты версии 3 передают последний номер запроса игрока, осада формата 23 сохраняет его вместе с вариантом. Прежний сохранённый голос считается первым.

Проверены вход до подведения итога и после него, личный номер при двух быстрых нажатиях, пропуск номера, повтор, ничья, активный отсчёт без участников с правом голоса до последнего тика и отдельная пауза при выходе обоих защитников. После загрузки на паузе сохраняются 1020 тиков, продолжает только участник с правом голоса. Активный отсчёт без голосующих задан отдельно на входе в правило таймера. Обычный выход последнего защитника при одном новичке останавливает осаду.

- `./gradlew -q test --tests '*Reward*Test' --tests '*PauseTest' --tests '*ObserverTest'` — 53.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Vote*Test' --tests '*Wave*Test' --tests '*Admission*Test' --tests '*Siege*Test' --tests '*Observer*Test' --tests '*Clearance*Test' --tests '*Pause*Test' --tests '*Golem*Test' --tests '*Core*Test' --tests '*InventoryLoss*Test' --tests '*Mining*Test' --tests '*OrdinaryDeath*Test' --tests '*Ready*Test' --tests '*Readiness*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest'` — 476.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test' --tests '*Reward*Test' --tests '*Wave*Test'` — 1434.
- `./gradlew -q build` — 1441 тест без ошибок и пропусков. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 183 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы в Siege, SiegePlayers, RewardPackets и RewardScreen. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Minecraft не запускался. Для сетевой проверки в 00.27–00.28 клиент и сервер обновлять вместе.

После проверки 6c29598 воспроизведён вход единственного уже проголосовавшего защитника, пока третий ждёт переноса. До исправления после входа счётчик сердец оставался нулевым вместо одного. При входе и при завершении переноса сервер теперь передаёт полный состав в правило подведения итога до показа кнопок. Проверены оба пути, отказ в смене решения после итога и ещё один вход в тот же тик. Вернувшийся с голосом сразу получает итог. Если в сети есть ещё один голосующий без решения, выбор остаётся открытым.

Повторены три команды тестов выше — 55, 478 и 1436 проверок. `./gradlew -q build` — 1443 теста без ошибок и пропусков. Проверены JAR и трекер, `javap -p -c` для Siege, SiegeData, SiegePlayers, ObserverReturn и DefeatReturn, а также порядок добавления в PlayerList до события входа в исходниках NeoForge 21.1.269. Minecraft не запускался.

После приёмки 26b66bc воспроизведены и исправлены пропущенный перенос добытчика до следующего тика и повтор номера 1 при открытии экрана после портала до получения подтверждения. MiningRenewalTest проверяет возврат к доступному входу при немедленном итоге на входе и при снятии паузы. RewardInputTest передаёт серверу смену решения до ответа на первое нажатие, проверяет сброс после выхода, новый выбор, Esc и продолжение голосования. Номер хранится на клиенте для текущего голосования независимо от пересоздания экрана.

`./gradlew -q test --tests '*Reward*Test' --tests '*PauseTest' --tests '*ObserverTest' --tests '*MiningRenewalTest'` — 70 проверок. Смежные команды из исходного ответа — 482 и 1440. `./gradlew -q build` — 1447 тестов без ошибок и пропусков. Повторены проверка JAR и трекера, `javap -p -c` для Siege и RewardScreen. Minecraft не запускался. Пересоздание экрана проверено на данных ввода и ответах сервера.

## Comments

Независимая приёмка 6c29598 выявила возможность сменить голос до тика после входа единственного участника с уже поданным голосом, пока другой защитник ждёт переноса. Проверяем вход и момент открытия доступа после переноса с полным составом онлайн. Зависимая 14.05 остаётся заблокированной.

Приёмка 26b66bc выявила пропуск немедленного переноса из шахты при ручном продолжении, если в этот момент уже решился исход. Перепроверяем также смену экрана между запросами. Зависимая 14.05 заблокирована.
