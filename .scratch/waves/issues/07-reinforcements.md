Status: resolved
Type: task
Blocked by: 02, [Цикл осады 03](../../siege-cycle/issues/03-clear.md)

# 07. Вывести резерв без превышения ста живых

[Спецификация](../spec.md) · [Сценарий 22](../spec.md#testing-decisions) · [Реестр №106, 107, 109](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Как встретить всю волну, если на поле нет мест?

**Результат** — Команда отражает нападение больше ста противников последовательными группами.

**Сценарий** — В одиночку начать волны 47 и 48 из рядовых по одному очку. Рядом обычный моб. Убрать двоих по очереди, затем зачистить поле.

**Зависимость** — Нужны выход группы и условие зачистки.

## Критерии приёмки

- [x] **Логический сервер** — При 100 и 102 выводит до 100, включая обязательного врага при его наличии. На ближайшем активном тике занимает каждое свободное место одним ожидающим. Малый состав выходит целиком.
- [x] **Данные для игроков** — Объявлены все 102, после двух гибелей осталось 100. Пока есть резерв или живой противник волны, победы нет.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сценарий 22. Сервер вызывает выход один раз в конце активного тика до ударов по ядру. Осада учитывает согласованный предел 100 живых вместе с обязательным противником. Размеры волн и порядок пополнения взяты из первой модели и [предварительного решения №106, 107, 109](../spec.md#бюджет-сложности-и-подкрепления). Сохранили формат волны, число вышедших и идентификаторы живых. Защитник и ожидающий следующую волну в другом измерении видят общий остаток в строке действий. Первая группа из 100 при 102 объявленных, после каждой из двух гибелей выходит по одному, остаток 101 и 100. Обычный моб мира исключён. На волне 47 сразу 100, на первой 8. Сверены весь порядок групп, две потери за тик, отказ в появлении, повторные события, обязательный противник на волнах 55 и 60, отсутствие победы до полной зачистки и единственная награда.

В `./gradlew -q test --tests '*ReinforcementsTest'` воспроизвели возврат погибшего в список живых при выходе другого, повторное занятие свободного места и продолжение выхода после паузы. Убрана перезапись списка в конце группы, каждое появление сразу добавляется к актуальному состоянию. После исправления прошли 12 тестов.

`./gradlew -q test --tests '*WaveAdaptationTest' --tests '*WaveRosterTest' --tests '*WaveScheduleTest' --tests '*InvasionPortalTest' --tests '*SiegeSaveTest' --tests '*CountdownTest' --tests '*GolemCombatTest' --tests '*CorePlacementTest' --tests '*RushTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*BattleEntitiesTest' --tests '*SiegePauseTest' --tests '*ReinforcementsTest' --tests '*ClearanceTest' --tests '*PauseTest'` (255), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest' --tests '*WaveRosterTest' --tests '*CorePlacementTest' --tests '*BaseBoundaryTest' --tests '*SiegeTest' --tests '*InvasionPortalTest' --tests '*ArrivalPlatformTest' --tests '*WaveScheduleTest' --tests '*BreachGolemModelTest' --tests '*GolemCombatTest' --tests '*GolemAlertTest' --tests '*WaveAdaptationTest' --tests '*RushTest' --tests '*ReinforcementsTest'` (451), `./gradlew -q build` (462) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, совпадение 84 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Minecraft не запускался. Восстановление пропавшего проверяет 05.08, заработок — 10.01, отдельную панель — 14.02.

Повторная проверка после 8e8216c. В управляемой модели мира при однократном повторном выходе из проверки загрузки на волне 48 выходили 102 вместо 100. Если осада вставала на паузу в поиске поверхности, выходил один вместо нуля. Защита от вложенного выхода теперь охватывает проверку загрузки, после обращения к миру повторно проверяются пауза, номер боя и право выхода. Штатный адаптер таких вложенных вызовов не делал. `./gradlew -q test --tests '*ReinforcementsTest'` воспроизвёл обе ошибки, после исправления прошли 14 тестов. Для тех же профильных и смежных фильтров выше прошли 257 и 453 теста. `./gradlew -q build` — 464 теста без ошибок и пропусков. Повторены проверки JAR и `git diff --check`. Minecraft не запускался.

## Comments

После проверки 8e8216c штатный адаптер принят. На границе игровой логики независимо воспроизвели превышение лимита при повторном входе из проверки загрузки и выход на паузе из проверки площадки. До исправления 05.08 отложена, 09.05 и 14.02 остаются заблокированы.
