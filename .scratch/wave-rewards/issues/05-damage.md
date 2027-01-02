Status: resolved
Type: task
Blocked by: 01, [Орудия 03](../../weapons/issues/03-projectiles.md)

# 05. Усилить попадания команды по волне

[Спецификация](../spec.md) · [Реестр №176, 179, 214](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как применяется награда к групповому попаданию?

**Результат** — Общая награда усиливает атаки защитников, их орудий и ловушек по противникам волны.

**Сценарий** — Сравнить одинаковые атаки игрока, ловушки и орудий до и после выбора +10%, затем после повторного выбора и поражения.

**Зависимость** — Проверяется бонус в том числе по области попадания орудий.

## Критерии приёмки

- [x] **Логический сервер** — Учитывает прибавку один раз на каждую поражённую цель волны. Повтор даёт +20% от базы, сохраняет дробный урон. Не меняет урон обычным мобам.
- [x] **Данные для игроков** — Изменения здоровья соответствуют попаданиям и действующему бонусу. После поражения бонус снят.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сервер применяет множитель один раз до обычной защиты. Для удара защитника, его стрелы и [ловушки](../spec.md#урон-по-противникам-волны) сверяем источник, номер боя и UUID цели. Владелец стрелы доступен по UUID после выхода. Для раздатчика запоминаем срабатывание на время вызова и сохраняем происхождение при запуске снаряда. Используем имеющиеся отметки построек и падающих блоков. Орудие сохраняет уже усиленный выстрел, поэтому при попадании не умножаем урон повторно. Правила атрибуции ловушек предварительные. Для старого снаряда без признака раздатчика происхождение неизвестно.

Проверили две победы и общий выбор, загрузку в подготовке и в полёте, выстрелы обоих орудий, второй удар в пределах области камнемёта по другой цели, точное здоровье каждого задетого противника в сообщениях обоим игрокам. Обычный моб на траектории не пострадал. В первой модели урон 3,75 стал 4,125 и 4,5. Без привязки к этим значениям проверены пауза, отключение, наблюдение, посторонний источник, потеря бонуса при поражении, вложенные срабатывания раздатчиков и сохранение отметки. Обычный урон и здоровье моба передаются штатными средствами игры.

Первый запуск `./gradlew -q test --tests '*DamageRewardTest'` выявил отсутствие проверки источника в общем входе осады. После подключения все семь случаев прошли. В локальных исходниках NeoForge 21.1.269 и через `javap -p -s -c` проверены сигнатуры и места вызовов для трёх контактных блоков, раздатчика, поля ownerUUID, проверки опоры и обработки урона.

- `./gradlew -q test --tests '*DamageRewardTest' --tests '*Weapon*Test' --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Gate*Test' --tests '*ClearanceTest'` — 282.
- `./gradlew -q test --tests '*Reward*Test' --tests '*Wall*Test' --tests '*Breach*Test' --tests '*Assault*Test' --tests '*Route*Test' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*BaseBoundaryTest' --tests '*Construction*Test' --tests '*Approach*Test' --tests '*Siege*Test' --tests '*ResetBaseTest' --tests '*TeamHealthTest' --tests '*Weapon*Test' --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Golem*Test' --tests '*BattleEntitiesTest' --tests '*Gate*Test' --tests '*Artifact*Test' --tests '*Wave*Test' --tests '*Pause*Test'` — 925.
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test' --tests '*Shop*Test' --tests '*Reward*Test' --tests '*Wave*Test' --tests '*TeamHealthTest' --tests '*Wall*Test'` — 1502.
- `./gradlew -q build` — проверено 1509, ошибок и пропусков нет. Через Python zipfile, json и XML проверены отчёты, классы, метаданные, ресурсы, 69 JSON и по 183 ключа переводов в `build/libs/everdeep-0.1.0.jar`. Через `javap -p -c` проверены вызовы в Siege, WaveAttack, TrapDamage, WeaponFire, BaseConstruction и новых Mixin. Проверены `git status --short`, `git diff`, `git diff --cached`, `git diff --check` и статусы карты.

Minecraft не запускался. Работа внедрений в игровом движке, изменение здоровья на двух реальных клиентах, попадание в природный и поставленный кактус, выстрел раздатчика и подрыв динамита остаются для 00.27–00.28.

### Исправление после приёмки 790cc69

В исходниках и через `javap -c -p` для NeoForge 21.1.269 сверены BlockBehaviour.onExplosionHit, IBlockExtension.onBlockExploded, TntBlock.wasExploded и PrimedTnt. При цепном взрыве до появления сущности исчезает отметка установки, а игра не сохраняет владельца зажжённого динамита. На изолированном стенде с подменёнными входами оба случая дали 10 вместо 11. В `./gradlew -q test --tests '*DamageRewardTest'` обе регрессии дали 4 вместо 4,4. Теперь на время подрыва конкретного блока сохраняется его отметка, а UUID поджигателя попадает в данные сущности и доступен следующему взрыву. Признак ловушки работает и при наличии владельца. Старым сущностям без сохранённого владельца его задним числом не приписываем.

Прошли все 10 профильных проверок. В тестах извлекаем UUID стрелка через ProjectileAccess, сравниваем здоровье и сообщения об орудиях независимо от чисел первой модели, повторяем попадания команды и орудий после поражения, загрузки и установки нового ядра. На отдельном стенде `javac -proc:none` и `java -ea` с JAR и подменами входов игрового движка проверены 16 сочетаний отметки, личного поджига, цепного подрыва и перезагрузки. В `javap -p -c` проверены TrapExplosionMixin, TrapDamage, WaveAttack и Siege. С теми же тремя фильтрами выше прошли 285, 928 и 1505 проверок. В `./gradlew -q build` прошли 1512 без ошибок и пропусков. Повторены проверки JAR, переводов, Git и карты. Проверка реальных взрывов и внедрений в Minecraft остаётся в 00.27–00.28.

### Исправление после приёмки ea20a91

Воспроизведены потеря усиления при выходе стрелка до поджигания динамита огненной стрелой и отмена взрыва отмеченной ловушки, когда к моменту попадания поджигатель стал наблюдателем. Через `WaveAttack.onDamage` на прежней сборке получены 10 и 0 вместо 11. В `./gradlew -q test --tests '*DamageRewardTest'` обе регрессии подтверждены событиями LivingIncomingDamageEvent с результатами 4 и 0 вместо 4,4. После исправления прошли 12 профильных проверок. Огненная стрела передаёт UUID стрелка или отметку раздатчика в момент поджигания. При попадании по волне учитываем уже запущенные снаряды и заряды отдельно от новых действий наблюдателя. Проверены смерть при живом союзнике, пауза, новая прямая атака, сохранение и возвращение, поджог стрелой раздатчика и выход стрелка. У обычных мобов сохранена прежняя обработка.

На изолированном стенде с подменами входов Minecraft (`javac -proc:none`, `java -ea`) проверены вызовы WaveAttack.onDamage, SiegePause.restricted, TrapDamage.launched и TrapDamage.ignite. Отмеченный динамит у живого и погибшего поджигателя до и после загрузки даёт 11. Стрела защитника зажигает неотмеченный динамит с тем же результатом при подключении и после выхода. Повторены 16 сочетаний взрывов, через `javap -c -p -verbose` сверены сигнатура TntBlock.onCaughtFire и вызовы обработчиков в JAR. Три фильтра выше дали 287, 930 и 1507 проверок. В `./gradlew -q build` прошли 1514 без ошибок и пропусков. Повторены проверки JAR, переводов, Git и карты. Minecraft и Mixin в игре проверяются в 00.27–00.28.

## Comments

Повторно открыта после приёмки 790cc69. При подрыве другого отмеченного блока TNT игра сначала убирает его, а при загрузке уже зажжённого защитником TNT теряет владельца. Проверить перенос этих данных до взрыва и урон в новой осаде. Зависимая 00.22 остаётся открытой.

Проверка ea20a91 через WaveAttack.onDamage выявила отмену командного взрыва, если к моменту попадания поджигатель стал наблюдателем, а ссылка на него ещё есть. До загрузки урон 0, после загрузки 11. Проверить также зажигание огненной стрелой после выхода стрелка. Зависимая 00.22 остаётся открытой.
