Status: resolved
Type: task
Blocked by: 02, 03, [Цикл осады 04](../../siege-cycle/issues/04-pause.md)

# 04. Сохранить бой для отключившегося союзника

[Спецификация](../spec.md) · [Сценарии 13, 17](../spec.md#testing-decisions) · [Реестр №25, 40, 86](../../start-questions.md#приложение-реестр-решений) · [Карта задач](../../siege/tasks.md)

**Вопрос** — Закончится ли бой, если выживший союзник вышел?

**Результат** — Если живой союзник отключён, команда может продолжить с его возвращением.

**Сценарий** — Один защитник выходит живым, второй погибает. Вернуть сначала погибшего, затем живого. Отдельно проверить уничтожение ядра в момент гибели.

**Зависимость** — Нужно различить наблюдение, паузу и окончательный исход.

## Критерии приёмки

- [x] **Логический сервер** — Пока ядро цело, погибший наблюдает, игра приостановлена. Продолжить может вернувшийся живой. При потере ядра фиксируется одно поражение.
- [x] **Данные для игроков** — Статус и доступ к продолжению различаются, выход не засчитывается смертью.
- [x] Воспроизвести описанный сценарий [в коде без запуска Minecraft](../../architecture/spec.md#граница-проверки). Сверить изменения мира и ответ каждому участнику, отделяя [первую модель](../../balance/spec.md) от согласованных правил.

## Answer

При выходе живого защитника его место сохраняется. После гибели оставшегося защитника бой останавливается, если ядро цело. Участник без права продолжения видит ожидание, живой защитник — ссылку и команду. Сервер использует одну проверку права для команды и подсказок. Предварительное решение для №86 — до паузы в конце активного тика разрешить уже наступивший удар без новой группы. Потеря ядра имеет приоритет.

OfflineAllyTest проверяет выход живого, гибель второго, сохранение и вход сначала наблюдателя, затем живого защитника, разные статусы и возможность продолжения, повтор команды и состав волны. Отдельно проверены один исход при разрушении ядра в обоих порядках, несмертельный удар, запрет выхода подкреплений на паузе и интервал ударов после загрузки.

`./gradlew -q test --tests '*OfflineAllyTest'` сначала выявил отсутствие проверки доступа и разрешения удара перед паузой, после реализации 4 теста прошли. `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest'` (241), `./gradlew -q build` (275) без ошибок и пропусков. Через zipfile и JSON проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, по 68 одинаковых ключей локализации, отсутствие тестовых NBT. `git diff --check` пройден. Игра не запускалась. Фактические клики и заморозку игрового мира проверяем в 00.27–00.28.

После FAIL для d2c7938 воспроизвёл преждевременную паузу с потерей смертельного удара при выходе наблюдателя и пропуск ручного продолжения при входе союзника до конца тика. Отдельно выявлено раннее объявление активного боя. Запоминаем требование паузы при гибели, учитываем отключённых защитников по событиям выхода, входа и ручного продолжения. Решение о паузе принимается после удара. До этого момента вошедший не получает объявления активного боя, подкрепления закрыты. Интервал в проверке взят из CoreAttack, урон проверяется относительно сохранённого здоровья.

`./gradlew -q test --tests '*OfflineAllyTest'` до правки 2 сбоя из 6, при добавлении проверки объявления 1 из 7, после исправлений 7 из 7. Проверены оба порядка подключения, восстановление после перезапуска и пауза до команды. `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest'` (244), `./gradlew -q build` (278), все прошли. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, по 68 одинаковых ключей локализации, отсутствие тестовых NBT и `git diff --check`. Без запуска Minecraft.

После FAIL для f9e8687 исправлен вход защитника до окончания загрузки противников из сохранения формата 2. Независимо от готовности объявления сразу учитываем его присутствие. Если другой защитник погиб, команда продолжает без второй паузы и после пересчёта получает достоверный остаток. Проверено завершение этого боя победой.

`./gradlew -q test --tests '*SiegeSaveTest.aDefenderJoining*' --tests '*SiegeSaveTest.theFirstPlayerReceives*' --tests '*OfflineAllyTest'` до правки 1 сбой из 9, после исправления 9 из 9. `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest'` (245), `./gradlew -q build` (279), все прошли. Проверены JAR 0.1.0, основной класс, метаданные, mixin, 15 JSON, по 68 одинаковых ключей локализации, отсутствие тестовых NBT и `git diff --check`. Без запуска Minecraft.

После FAIL для 1d0b210 воспроизведено отсутствие сообщения наблюдателю в сохранении формата 2. Сервер при входе и гибели передаёт обоим личный статус с номером волны и сообщением о пересчёте через SiegeDisplay. Защитник продолжает бой без повторной команды. Проверены чат и строка действий для обоих, отсутствие неверного остатка до загрузки и одинаковый остаток после неё.

`./gradlew -q test --tests '*SiegeSaveTest.aDefenderJoining*' --tests '*SiegeSaveTest.theFirstPlayerReceives*' --tests '*OfflineAllyTest'` до исправления 1 сбой из 9, после него 9 из 9. `./gradlew -q test --tests '*ExpeditionTest' --tests '*Mining*' --tests '*ReadinessTest' --tests '*CountdownTest' --tests '*PauseTest' --tests '*Admission*' --tests '*SiegeSaveTest' --tests '*ClearanceTest' --tests '*Defeat*' --tests '*OrdinaryDeathTest' --tests '*RewardHealthTest' --tests '*SiegePauseTest' --tests '*SiegeDisplayTest' --tests '*RewardDeliveryTest' --tests '*ObserverTest' --tests '*CoreStorageTest' --tests '*CoreRepairTest' --tests '*BattleEntitiesTest' --tests '*ObserverItemsTest' --tests '*ResetBaseTest' --tests '*CoreAttackTest' --tests '*OfflineAllyTest'` (245), `./gradlew -q build` (279) прошли без ошибок и пропусков. Проверены основной класс, метаданные JAR 0.1.0, mixin, 15 JSON, одинаковые 68 ключей переводов, отсутствие тестовых NBT и `git diff --check`. Фактическое отображение в игре отложено до 00.27–00.28.

## Comments

Проверка d2c7938. Вышедший в тик своей гибели наблюдатель мог вызвать паузу до удара, а вернувшийся до конца тика союзник — отменить необходимость ручного продолжения. Проверить порядок событий и отделить пример урона от правил паузы.

Проверка f9e8687 выявила лишнюю паузу в бою формата 2 при входе защитника до окончания восстановления списка противников. Отложенная отправка уведомления не должна откладывать учёт присутствия.

Проверка 1d0b210 выявила пропуск личного сообщения наблюдателю при гибели с живым союзником до пересчёта противников формата 2. Проверить доставку статусов обоим игрокам без преждевременной передачи остатка.
