Status: resolved
Type: task
Blocked by: 01, 02

# 03. Довести выпущенный снаряд до первого столкновения

[Спецификация](../spec.md) · [Сценарии 23, 39](../spec.md#testing-decisions) · [Реестр №93, 126, 154, 155, 159](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Можно ли уйти от выстрела или ускорить его перезарядкой?

**Результат** — Снаряд может промахнуться по движущейся цели, а перестановка орудия не даёт лишнего выстрела.

**Сценарий** — Двигать цель после выстрела, закрыть стеной или убить. Затем проверить дозарядку, перестановку в бою, пролом орудия и конец волны.

**Зависимость** — Сопоставляются реальные выстрелы обоих орудий.

## Критерии приёмки

- [x] **Логический сервер** — Стреляет с начала боя при заблаговременной подготовке, после установки в бою ждёт интервал. Пополнение не ускоряет. Снаряд летит без наведения до первого столкновения, завершение волны отменяет полёт.
- [x] **Данные для игроков** — Виден фактический удар или промах. При проломе выпадают только оставшиеся боеприпасы один раз, при сносе базы не выпадают и они.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Стрела и камень проходят отрезок за активный тик без наведения. До первого столкновения с телом или блоком виден след. Радиус камня отсчитываем от реального контакта. При промахе на пределе дальности урона нет. В [спецификации](../spec.md#полёт-снарядов) описаны предварительные скорости, сохранение в формате 16 и показ остатка сразу после выстрела. При одновременных итогах строка показывает последний.

В сценариях 23 и 39 для обоих орудий проверены готовность к бою, интервал после переноса и пополнения, одновременные действия, уклонение, гибель цели, перехват тонким телом, новая стена, равенство дистанций, укрытие и промах. Оба участника получают одинаковые сообщения. Проверены пауза посреди полёта, более раннее время мира, пролом, повторная загрузка после попадания, победа и поражение. При скользящем ударе у X = 0 в `./gradlew -q test --tests '*ProjectileTest.aGlancing*'` воспроизвели ложное укрытие перед стеной, исправили начало проверки со стороны подлёта и повторили проверку.

Прошли `./gradlew -q test --tests '*Turret*Test' --tests '*Launcher*Test' --tests '*Weapon*Test' --tests '*Projectile*Test'` (77), `./gradlew -q test --tests '*Turret*Test' --tests '*Core*Test' --tests '*AutoDrill*Test' --tests '*Siege*Test' --tests '*Wave*Test' --tests '*Breach*Test' --tests '*Base*Test' --tests '*Golem*Test' --tests '*Gear*Test' --tests '*HandDrill*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test'` (502), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test'` (1141), `./gradlew -q build` (1148 без пропусков). Проверены JAR, точка входа, метаданные, классы, ресурсы, 65 JSON, по 158 ключей двух переводов. Через `javap -p -s -c` проверены SiegeServer, WeaponFire, SiegeData, TurretOverlay и используемые сигнатуры NeoForge 21.1.269. Minecraft не запускался. На игровой приёмке проверить частицы, звук, читаемость строки и поведение в двух клиентах.

После FAIL для da418f5 на стендах Probe и Recovery (`javac -proc:none`, `java -ea`) и в тестах WeaponContactTest и TurretSaveTest воспроизвели касание рёбер, перекрытие в исходном блоке, приоритет преграды и UUID, ложное укрытие вдоль грани, потерю точной границы радиуса при косом ударе и промах после паузы при задержке сущностей. Исправления и предварительные решения указаны в [спецификации](../spec.md#полёт-снарядов). Включена также повторная установка того же вида. Скорость проверяется отдельно от правил столкновения. На повторных стендах точка пересечения стены (2, 70, 2) получилась (2, 70.5, 2.5), при X 0.4 противник задет, при ближайшем меньшем числе нет. После паузы с задержкой чанка и без неё попали при X 3.2. Через Save и Load подтверждён перенос полёта из JAR da418f5. Повторно прошли `./gradlew -q test` с тремя наборами фильтров выше (97, 522 и 1161), `./gradlew -q build` (1168), проверка JAR и `javap -p -s -c`. Затраты точного расчёта столкновений проверить при нагрузке в 00.18. Minecraft не запускался.

После FAIL для 120a0ee на стендах Mismatch, StartOfStep, ExactRadius и Retry (`javac -proc:none`, `java -ea`) и в тестах воспроизвели четыре дополнительных случая. Теперь проверка вида установки и повторный приём живого врага предшествуют выстрелам, начало шага едино для всех пересекающих его тел, граница радиуса не зависит от округления точки для отрисовки. В [спецификации](../spec.md#полёт-снарядов) уточнён порядок действий. В повторной проверке при замене орудия выстрел остановился на X 0.5. При равном контакте на X 2.5 преграда важнее тела, у двух тел первым задет меньший UUID. На точной границе при Z удара 2.4999999999999985 цель задета, за границей нет. При отказе принять врага с первой попытки стрела после восстановления попала при X 3.2. Прошли и предыдущие стенды Probe, Recovery. Повторно прошли `./gradlew -q test` с тремя наборами фильтров выше (109, 534, 1173), `./gradlew -q build` (1180 без пропусков) и проверка JAR. Игру не запускали.

После FAIL для 38e125a на стендах ExitFace, FarEdge, WallDistance, EdgeCover и EdgeLoad (`javac -proc:none`, `java -ea`) и в WeaponContactTest воспроизвели пропуск выходной грани, потери дальности при смещении, пропуск одной из четырёх плит вдоль ребра и изменение направления прежнего выстрела после переноса. Изменения описаны в [спецификации](../spec.md#полёт-снарядов). В формате 17 направление сохраняется десятичным вектором. Независимые образцы для обеих установок из da418f5 прошли двойную загрузку и попали в ребро (2, 70.5, 12). Проверили также сохранение из 38e125a через Save и Load. Повторные стенды прошли для всех четырёх плит, границы тика и смещений до миллиона блоков, включая преграду в конце полёта. Прошли `./gradlew -q test` с тремя наборами выше (129, 554 и 1193), `./gradlew -q build` (1200 без пропусков) и проверка JAR. Minecraft не запускался.

## Comments

Проверка da418f5 выявила асимметричное касание угла, пропуск нового блока вместо орудия, неверное укрытие на продолжении грани и погрешность радиуса при косом ударе. Проверяем точку и приоритет первого столкновения.

Проверка 120a0ee выявила пропуск другого орудия на месте выстрела после неполной записи мира. Сверяем состояние чанка до полёта и приоритеты у границ шага.

Проверка 38e125a выявила пропуск задней грани тела или преграды в точке начала шага. Сверяем обе стороны начальной точки.
