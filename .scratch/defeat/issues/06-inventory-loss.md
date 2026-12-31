Status: resolved
Type: task
Blocked by: 03, [Цикл осады 05](../../siege-cycle/issues/05-admission.md)

# 06. Применить потери участника при повторном входе

[Спецификация](../spec.md) · [Сценарий 17](../spec.md#testing-decisions) · [Реестр №57, 90–92](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — У кого пропадут вещи после нескольких пропущенных исходов?

**Результат** — Поздний вход применяет пропущенные потери только к участникам соответствующей осады.

**Сценарий** — Сравнить защитника, наблюдателя, отключившегося участника, ожидающего новичка и пропустившего осаду. Передать пропущенные победу и поражение, войти дважды.

**Зависимость** — Очистка зависит от исхода и фактического допуска к осаде.

## Критерии приёмки

- [x] **Логический сервер** — До доступа к миру учитывает исходы по порядку. У участников очищает руки, экипировку, курсор, сумки и инвентарь, отменяет старое возвращение. Не затрагивает эндер-сундук и неучаствовавших.
- [x] **Данные для игроков** — Каждый видит актуальный инвентарь. Вещи, собранные после потери, при повторном входе остаются, старые не возвращаются.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

Сервер сохраняет состав с первого допуска к подготовке или бою. Поражение назначает потерю каждому участнику этой осады. Сверяем личный номер при чтении игрока до отправки инвентаря, при входе и при поражении в сети. Удаляем переносимые предметы, курсор и остатки наблюдателя. Внешнее хранилище и эндер-сундук не очищаются этой операцией. Подробности и предварительные решения о переносе старых сохранений записаны в спецификации по №90–92.

InventoryLossTest проверяет сценарий 17 с гибелью команды и разрушением ядра, выход до волны и в бою, обычное возрождение, ожидание и последующий допуск новичка, пропущенную победу с более поздним поражением, две осады, повторный вход, разные порядки записи мира и игрока и отмену выдачи старой стопки. Проверены порядок очистки при закрытии меню и синхронизация на границе серверного адаптера. SiegeSaveTest дополнительно проверяет отсутствие потери при обычной смерти с обоими значениями keepInventory.

`./gradlew -q test --tests '*InventoryLossTest'` сначала выявил отсутствие механики. Затем воспроизведены потеря учёта нового поражения при отставании мира и пропущенная запись участия при выходе до автосохранения. После исправлений 8 из 8. `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest'` (254), `./gradlew -q build` (287) прошли без ошибок и пропусков. Проверены основной класс, метаданные JAR 0.1.0, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`.

Вещи в сумке рассматриваются как часть переносимой стопки. Реальные наполненные сумки Everdeep проверяются в 07.03. Старое сохранение не всегда содержит следы участия до первого боя. Игра не запускалась, фактическое содержимое меню и сетевой обмен проверяем в 00.27–00.28.

После FAIL для e672ca3 проверены все четыре замечания. При закрытии меню наблюдателя переполнение удерживается через ItemTossEvent до исхода. Загрузка с разрушенным ядром списывает вещи до первого доступа. Окончательный расчёт не дублирует потерю. На паузе учитывается возможность завершения боя по записи другого игрока без ручного продолжения. Допуск в подготовку проверяется после смены игрового режима. Гибель из файла игрока восстанавливает его участие до завершения осады и при позднем входе после неё.

Проверки меню сравнивают предметы на сервере, данные для клиента и отсутствие выпавших стопок. Вход и объявление проверяются через те же методы серверного адаптера, которые применяют потерю в моде. Примеры старых данных получены с помощью `javac` и `java` вызовом SiegeData.save и NbtIo.write из JAR 79fdda9. В тестах загружаются готовые файлы боя и поражения.

`./gradlew -q test --tests '*InventoryLossTest'` воспроизвёл два сбоя из 11 для ингредиентов, затем четыре из 16 для допуска, раннего доступа и порядка входа. Дополнительно один из 18 при записи гибели только у игрока и входе после конца осады. После исправлений `./gradlew -q test --tests '*InventoryLossTest' --tests '*SiegeSaveTest' --tests '*ObserverItemsTest'` (89), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest'` (264), `./gradlew -q build` (297) без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Без запуска Minecraft.

После FAIL для 808b18d подтверждения на паузе сохраняются вместе с персональными номерами потерь. Выход игрока и перезапуск до ручного продолжения больше не меняют результат. После разрушения ядра отменяем выпадение переносимых вещей участника при закрытии меню до окончания сноса. Во время смены мира добычи учитываем подготовку даже при остановленном таймере, включая доступ к ядру между тиками.

`./gradlew -q test --tests '*InventoryLossTest'` воспроизвёл один сбой из 19 при перезапуске и три из 21 для переполнения и участия. После исправления `./gradlew -q test --tests '*InventoryLossTest' --tests '*SiegeSaveTest' --tests '*ObserverItemsTest'` (92), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest'` (267), `./gradlew -q build` (300) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Игра не запускалась.

После FAIL для 20528d5 фиксируем допуск при продолжении подготовки и перед выходом из игрового режима. Проверены ход подготовки, склад, ремонт, продолжение и смена режима в период обновления шахты. Временная оплата маяка при принудительном закрытии больше не выпадает на землю даже за границей базы. Отмена выброса действует только во время списания у конкретного игрока. Проверен обычный выброс после него.

`./gradlew -q test --tests '*InventoryLossTest'` воспроизвёл два сбоя из 24, после правки прошли 25 проверок. После выделения общей подготовки сценариев `./gradlew -q test --tests '*InventoryLossTest' --tests '*SiegeSaveTest' --tests '*ObserverItemsTest'` (96), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest'` (271), `./gradlew -q build` (304) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Игра не запускалась.

После FAIL для 9420206 сервер учитывает новый режим сразу после успешного переключения. Событие до изменения могло быть отменено и ещё видело старый режим. Вход, выход, смена режима и ручное продолжение используют общую проверку доступности подготовки. Гость на паузе и зритель при нуле до возрождения защитника сохраняют вещи. Перешедший в выживание при открытой подготовке и сразу погибший с keepInventory теряет их после поражения команды. В тестах смена режима проходит через серверный обработчик SiegeData.onModeChanged и проверяется потеря после записи и загрузки мира.

`./gradlew -q test --tests '*InventoryLossTest'` воспроизвёл три сбоя из 28. После исправления `./gradlew -q test --tests '*InventoryLossTest' --tests '*SiegeSaveTest' --tests '*ObserverItemsTest'` (99), `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest' --tests '*InventoryLossTest' --tests '*StorageRemovalTest'` (274), `./gradlew -q build` (307) прошли без ошибок и пропусков. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Сигнатура и порядок смены режима сверены с исходниками ServerPlayer и ServerPlayerGameMode. Применение mixin в игре остаётся для 00.27–00.28. Minecraft не запускался.

## Comments

Проверка e672ca3. При гибели вне базы с заполненным инвентарём сетка крафта могла выбросить ингредиенты на землю при закрытии меню наблюдателя ещё до списания. Проверить сохранность ингредиентов после победы и их потерю при поражении.

Та же проверка выявила ранний доступ к вещам при загрузке разрушенной базы, зависимость повторного списания от порядка входа, пропуск участия после смены режима зрителя и при гибели, записанной только у игрока. Проверки меню и совместимости нужно вести по наблюдаемым результатам и реальным записям прежней версии.

Повторная проверка 808b18d выявила потерю подтверждения на паузе при перезапуске между выходом игрока и ручным продолжением. Сравнить повтор боя с перезапуском и без него, а также завершение без команды.

Дополнительно воспроизвести выпадение при закрытии верстака живым защитником после разрушения ядра и переход зрителя в выживание и обратно во время смены мира добычи.

Проверка 20528d5 выявила пропуск допуска при продолжении подготовки между сменами режима до следующего тика и выпадение временной оплаты маяка при принудительном закрытии меню во время самого списания.

Повторная приёмка 9420206 обнаружила лишнее списание при смене режима на нуле до возрождения и пропуск при мгновенной гибели после выхода из режима зрителя. Проверяем также вход и выход без снятия паузы. Зависимые 07.03 и 00.17 остаются открыты.
