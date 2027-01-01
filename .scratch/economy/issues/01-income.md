Status: resolved
Type: task
Blocked by: [Волны 01](../../waves/issues/01-roster.md)

# 01. Зачислить заработок всей команде

[Спецификация](../spec.md) · [Сценарий 14](../spec.md#testing-decisions) · [Реестр №96, 167](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Кому засчитается гибель от лавы?

**Результат** — Любая реальная гибель противника волны увеличивает общую казну.

**Сценарий** — Из пустой казны дать трём одинаковым противникам погибнуть от игрока, орудия и лавы при выплате 10. Убить обычного моба и повторно доставить событие.

**Зависимость** — Выплата зависит от принадлежности волне и оплаченной стоимости врага.

## Критерии приёмки

- [x] **Логический сервер** — Начисляет 30 ровно один раз. Ловушка и падение равноценны. В модели платит 2 за очко стоимости. Гибель при поражении входит в заработок до сброса, удаление выживших не оплачивается.
- [x] **Данные для игроков** — У обоих один остаток, после поражения ноль. Сумма заработанного до трат доступна для итогов.
- [x] При полном расходе бюджета проверить доход на волнах 1/5/10 и за 1–10 для одного 16/32/52 и 340, двоих 24/48/78 и 510, четверых 40/80/130 и 850. На 48-й одиночке за 102 рядовых причитается 204.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

В сценарии 14 при ставке из примера после гибели рядовых от игрока, орудия и лавы у обеих сторон 30 монет. Повтор и посторонний моб ничего не добавляют. После ловушки и падения у обоих 50. Пять причин представлены на входе Siege подтверждёнными смертями разных противников. Сервер принимает LivingDropsEvent у моба волны, сверяет бой и UUID. Ни источник урона, ни выпадение предмета, ни личность убийцы не нужны. Восстановление пропавшего противника и удаление при поражении выплат не дают.

[Правила и предварительные решения](../spec.md#выплата-за-противника-волны) по №96 и 167. В первой модели на волнах 1 / 5 / 10 и суммарно за 1–10 получены 16 / 32 / 52 и 340 у одного, 24 / 48 / 78 и 510 у двух, 40 / 80 / 130 и 850 у четырёх. На волне 48 у одного 100 вышедших и 2 из резерва принесли 204. Остаток виден в бою, при ожидании возвращения, на голосовании и при подготовке. Для последних двух защитников проверены обе локали в сообщениях возвращения и голосования.

Проверены сохранение оплаченного ранга, перенос старых данных, пауза, запоздалое событие, предел суммы, ремонт монетами и одновременная с материалом выплата, сохранение выбранного усиления отдельно от заработка. При тратах 10 из 10 и гибели мини-босса вместе с последним защитником перед сбросом остаётся 8, после сброса у обоих 0, в истории 18. При гибели последнего врага с ядром осада проиграна. Последний заработок доступен для [книги итогов](../../interface/spec.md) и после установки нового ядра.

Проверки

- `./gradlew -q test --tests '*Income*Test'` (17).
- `./gradlew -q test --tests '*Income*Test' --tests '*Wave*Test' --tests '*Siege*Test' --tests '*Core*Test' --tests '*Golem*Test' --tests '*Defeat*Test' --tests '*ClearanceTest' --tests '*Observer*Test' --tests '*OrdinaryDeathTest' --tests '*ResumeReserveTest' --tests '*Weapon*Test' --tests '*ReinforcementsTest' --tests '*ResetBaseTest'` (504).
- `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest' --tests '*ResumeReserveTest' --tests '*Assault*Test' --tests '*SiegeWallsTest' --tests '*BreachSaveTest' --tests '*BreachTest' --tests '*RouteTest' --tests '*ApproachTest' --tests '*Trap*Test' --tests '*AftermathTest' --tests '*Builder*Test' --tests '*MiningRecoveryTest' --tests '*Stranded*Test' --tests '*Bag*Test' --tests '*CoreRecipeTest' --tests '*StoragePacketsTest' --tests '*CreativePickupTest' --tests '*HandDrill*Test' --tests '*AutoDrill*Test' --tests '*CoreDrillClickTest' --tests '*CoreInputTest' --tests '*LavaCool*Test' --tests '*Jetpack*Test' --tests '*Artifact*Test' --tests '*Turret*Test' --tests '*Weapon*Test' --tests '*Launcher*Test' --tests '*Projectile*Test' --tests '*Pusher*Test' --tests '*Income*Test'` (1347).
- `./gradlew -q build` (1354 без ошибок и пропусков), проверка JAR 0.1.0, точки входа, метаданных, классов, mixin, ресурсов, 69 JSON, 162 ключей переводов, `git diff --check`. Сверены регистрация с получением отменённых событий, LivingEntity.die и dropAllDeathLoot в исходниках NeoForge 21.1.269 и `javap -p -c -cp build/classes/java/main dev.jayse.everdeep.server.WaveAttack`. Minecraft не запускался. Создание событий в игре, реальный обмен и отображение остаются для 00.27–00.28.

После приёмки aab3eee воспроизвели пропуск выплаты в мире формата 2 командой `./gradlew -q test --tests '*SiegeSaveTest.aRealDeath*'`. Моб загружался, но до пересчёта сервер ещё не знал его UUID. Теперь зачисление возможно сразу при действительной гибели. Исключены повтор после загрузки прежней копии чанка и зачёт чужого боя или другой волны. При оставшемся в Крае противнике пересчёт не даёт победы до его смерти. Проверены реальные снимки формата 19 из JAR 6d25622 для волн 1 / 5 / 10, подготовленные через `javac -proc:none` и `java -ea` с SiegeData.save. После старых 20 монет, выплаты, ремонта за 10, загрузки и поражения в истории остались 22 / 28 / 36, у игроков 0. Проверка сохранения усиления больше не зависит от его точного значения.

`./gradlew -q test --tests '*Income*Test' --tests '*SiegeSaveTest' --tests '*BattleEntitiesTest'` (90), предыдущие смежные прогоны (506 и 1349) и `./gradlew -q build` (1356) прошли. Проверены точка входа, версия, классы, ресурсы, 69 JSON и 162 ключа. `unzip -Z1` подтвердил отсутствие тестов и SNBT в JAR. Игру не запускали.

После проверки 8eeea66 воспроизвели ложную победу при отсутствии чанка выжившего в Крае и удалении живого зомби в Верхнем мире, а также приём старой копии раненого. При завершении пересчёта формата 2 сохраняем известных противников со снимками осады и проверяем метку и измерение до их регистрации. После перезапуска враг с 3,5 здоровья ждёт загрузки своего участка и занимает место до реальной гибели. Сервер отклоняет старую копию и платит за гибель один раз.

`./gradlew -q test --tests '*ResumeReserveTest.anEnemySavedDuringRecount*' --tests '*ResumeReserveTest.theRecountCannot*'` (3 ошибки до правки, 3 успешных проверки после), `./gradlew -q test --tests '*Income*Test' --tests '*SiegeSaveTest' --tests '*BattleEntitiesTest' --tests '*ResumeReserveTest'` (118), те же смежные прогоны (509 и 1352), `./gradlew -q build` (1359) и проверка JAR 0.1.0, классов, 69 JSON и 162 ключей прошли. Minecraft не запускался.

## Comments

Приёмка aab3eee обнаружила потерю выплаты за врага старого формата 2, если он погиб после загрузки моба, но до завершения пересчёта. Повторно проверить миграцию, окончание боя и защиту от повторной выплаты.

Проверка 8eeea66 обнаружила, что завершение пересчёта теряет уже известного противника из незагруженного чанка и пропускает устаревшую копию раненого. Проверить обе ситуации и удаление без смерти.
