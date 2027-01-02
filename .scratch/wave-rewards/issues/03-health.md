Status: resolved
Type: task
Blocked by: 01, [Поражение 03](../../defeat/issues/03-last-defender.md)

# 03. Повторно увеличить здоровье команды и ядра

[Спецификация](../spec.md) · [Сценарий 41](../spec.md#testing-decisions) · [Реестр №175–177, 214](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Что произойдёт с недостающим здоровьем при двух улучшениях?

**Результат** — Временное улучшение здоровья действует до конца осады, включая новых участников.

**Сценарий** — Выбрать дважды максимум ядра, отдельно дополнительное сердце раненым. Допустить новичка, проиграть и поставить новое ядро.

**Зависимость** — Повторно выбранные улучшения прекращаются с поражением.

## Критерии приёмки

- [x] **Логический сервер** — Без технологий максимум 1000 → 1100 → 1200. Сохраняет недостающее здоровье. Сердце действует для каждого с допуска, в том числе после возвращения. При поражении оба эффекта сняты.
- [x] **Данные для игроков** — У обоих одинаковый максимум ядра и актуальные личные сердца. Новое ядро без технологий снова имеет 1000.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В сценарии 41 дважды выбрано усиление ядра. В первой модели без технологий максимум 1000 → 1100 → 1200, текущее здоровье 862,5 → 962,5 → 1062,5. Оба участника получают текущее и максимальное значения в чате и строке действий. Они сохраняются при перезапуске и видны в сообщении о паузе.

При двух выборах сердца у раненых 13,5 → 15,5 → 17,5 и 6 → 8 → 10. Увеличение и возврат из Края не лечат прежние ранения. Повторный вход не добавляет здоровье. При поражении исчезают оба эффекта, следующее ядро имеет 1000 из 1000.

Воспроизведены и исправлены преждевременная выдача зрителю и пропуск выдачи при входе в бой, который участник осады пропустил. Для проверки [№175](../spec.md#здоровье-команды-и-ядра) решение перенесено из снимка текущей волны в Siege, где доступен сохранённый состав всей осады. В тесте повторного входа с ожидающим переносом явно задан уже состоявшийся допуск. Сохранено ожидание 12 единиц здоровья на обоих входах. Отдельно проверено отсутствие награды до первого допуска при таком же ожидании. Учитываются допуск после смены режима, во время объявления и после переноса. Порядок снятия сердец до обработки поражения сохранён.

- `./gradlew -q test --tests '*TeamHealthTest' --tests '*Reward*Test' --tests '*ResetBaseTest' --tests '*SiegeDisplayTest' --tests '*ClearanceTest' --tests '*ObserverTest'` — 75.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Vote*Test' --tests '*Wave*Test' --tests '*Admission*Test' --tests '*Siege*Test' --tests '*Observer*Test' --tests '*Clearance*Test' --tests '*Pause*Test' --tests '*Golem*Test' --tests '*Core*Test' --tests '*InventoryLoss*Test' --tests '*Mining*Test' --tests '*OrdinaryDeath*Test' --tests '*Ready*Test' --tests '*Readiness*Test' --tests '*InvasionPortalTest' --tests '*OfflineAllyTest' --tests '*TeamHealthTest' --tests '*ResetBaseTest' --tests '*Defeat*Test'` — 507.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test' --tests '*Reward*Test' --tests '*Wave*Test' --tests '*TeamHealthTest'` — 1446.
- `./gradlew -q build` — проверено 1453, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 183 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы в Siege, SiegePlayers, ObserverReturn, SiegeDisplay и SiegeMessages. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

После выравнивания отступа повторены `./gradlew -q test --tests '*SiegeDisplayTest'` и сборка. Проверен порядок пересоздания игрока в ServerPlayer.restoreFrom по исходникам NeoForge 21.1.269. Minecraft не запускался. Отображение сердец и полосы ядра в игре проверяется в 00.27–00.28.

### Повторная проверка после 7029ced

Четыре новых случая в `./gradlew -q test --tests '*TeamHealthTest'` воспроизвели пропуск двух сердец на паузе в подготовке и бою, лечение выжившего с 10 до 12 при входе после гибели всех защитников и сохранение старого бонуса у зрителя. Теперь при сообщении о паузе обновляем сердца до продолжения, после наступления поражения и без допуска используем пустой набор наград. Выживший сохранил 10 и до удаления ядра, и после. Прежний модификатор зрителя снят. Повторный запуск прошёл, 10 проверок. В сценарии 41 перед поражением выбраны по два усиления обоих видов, у нового ядра 1000 из 1000.

Отделили проверки допуска от параметров первой модели. В отдельной копии WaveRewards через `javac -proc:none` и JUnit Platform Launcher подставили 4 вместо 2. Из десяти случаев отреагировала только проверка первой модели с заданным размером сердца. В моде размер не менялся.

Проверки повторены по трём командам выше в том же порядке, прошли 79, 511 и 1450 тестов. `./gradlew -q build` — 1457 без ошибок и пропусков. Повторно проверены JAR, все классы, метаданные, 69 JSON и по 183 ключа переводов, через `javap -p -c` проверены Siege и SiegeDisplay. Проверены карта, статус, обе разницы Git и их пробелы. Игровая проверка остаётся в 00.27–00.28.

### Восстановление при раздельной записи мира и персонажа после 9461baf

Проверки `./gradlew -q test --tests '*TeamHealthTest'` воспроизвели повторное лечение 20 → 22 при сохранении персонажа раньше допуска в мире, в прежней записи без подтверждения допуска и при загрузке мира до поражения. Восстанавливаем допуск по новой записи о вручении сердца в данных персонажа, при снятии учитываем уже начисленный прирост до следующей осады или обычного возрождения. Старый модификатор зрителя участия не подтверждает. Проверены обе очередности сохранения. Дополнительные поля находятся в данных персонажа, формат мира не изменился.

После двух сердец и двух усилений ядра до исправления оставшемуся в игре выдавался бонус +4, вернувшемуся +0, обоим показывался максимум 1200 после поражения. При гибели всех защитников также воспроизведено сохранение бонуса в ожидании загрузки базы. Теперь оба исхода сразу обнуляют здоровье и временные награды. У обоих игроков до удаления базы 0 из 1000 и нет дополнительных сердец. Дважды проверили ожидание загрузки, затем завершение поражения.

С теми же тремя командами фильтрации прошли 85, 517 и 1456 тестов. При подстановке удвоенного размера сердца через `javac -proc:none` в отдельную копию осталась зависимость одного старого теста наблюдателя от числа 4. Заменили число на исходный бонус команды, повторили `./gradlew -q test --tests '*ObserverTest' --tests '*TeamHealthTest' --tests '*ResetBaseTest'` (38). В изолированной копии теперь реагирует лишь проверка размера сердца первой модели. `./gradlew -q build` — 1463 без ошибок и пропусков. Проверены состав, классы, метаданные и ресурсы JAR, 69 JSON, по 183 ключа переводов, вызовы в SiegeData, SiegePlayers, SiegeDisplay, SiegeServer и Siege.View через `javap -p -c`. Проверены карта, статус, обе разницы Git и их пробелы. Игровая проверка запланирована в 00.27–00.28.

## Comments

Приёмка 7029ced вернула задачу. Воспроизвести вход на паузе в подготовке и бою, вход после гибели всех защитников до расчёта поражения и старый бонус у зрителя без допуска. Отделить проверки допуска от размеров наград и довести сценарий до поражения после двух усилений ядра.

Приёмка 9461baf подтвердила предыдущие исправления и выявила повторное лечение при сохранении персонажа раньше допуска в мире и разное время снятия бонусов у двух игроков между смертельным ударом и удалением базы. Проверить обе очередности сохранения, окончание боя и численные ожидания в затронутых тестах.
