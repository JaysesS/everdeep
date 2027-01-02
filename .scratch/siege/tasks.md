# Everdeep 1.0.0 — карта задач

[Спецификации](map.md) · [Сквозные проверки](#сквозные-проверки) · [Выпуск 1.0.0](#выпуск-100) · [История](#история-обсуждений) · [Правила трекера](../../docs/agents/issue-tracker.md#отметка-в-карте-задач)

## Notes

В план входят **90 игровых задач**, **12 сквозных проверок** и **6 задач подготовки выпуска**. Ещё 11 закрытых раундов обсуждения собраны в конце. Цель плана — [проверенный комплект для распространения](issues/29-distribution.md). Публикация на внешней площадке в план не входит.

Код `02.01` означает первую задачу темы 02. Префикс 00 обозначает общие задачи в Siege. После названия стоят ссылки на игровые сценарии с символом №, затем на прямые блокировки. Номера вопросов из [реестра](../start-questions.md#приложение-реестр-решений) указаны отдельно в файлах задач.

**С чего начать.** По [порядку из реестра](../start-questions.md#приложение-реестр-решений) №15 сначала проверить установку [02.01](../core/issues/01-place.md), подготовку [03.01](../siege-cycle/issues/01-countdown.md), зачистку [03.03](../siege-cycle/issues/03-clear.md), урон [02.03](../core/issues/03-hits.md) и поражение [04.03](../defeat/issues/03-last-defender.md). Для независимого старта также доступны вылазка [01.01](../worlds/issues/01-expedition.md), сумки [07.01](../expedition-gear/issues/01-bags.md), ручной бур [07.04](../expedition-gear/issues/04-hand-drill.md), охладитель [07.09](../expedition-gear/issues/09-cooler.md), джетпак [07.10](../expedition-gear/issues/10-jetpack.md) и инструкция [00.25](issues/25-guide.md). Перед выбором сверить актуальные статусы.

### Как отметить выполнение

1. Брать свободную задачу, у которой все записи из `Blocked by` имеют `Status: resolved`. Перед началом поставить `Status: claimed`. Метка `ready-for-agent` сама по себе не снимает блокировки.
2. После выполнения всех критериев отметить их в файле задачи и записать в `## Answer` результат, проверенные сценарии и команды.
3. **В той же правке** поставить `Status: resolved`, заменить `[ ]` на `[x]` только у соответствующей строки этой карты и добавить краткий вывод со ссылкой в [Decisions so far](#decisions-so-far). Если задача открыта повторно, снять отметку. При неполной проверке оставить строку открытой и записать причину в `## Comments`.

### Общие условия приёмки

- Для каждой игровой задачи довести действие до результата в моде. Включить необходимые регистрации, сохранение, адаптеры NeoForge, действия клиента, ресурсы и отображение. Заданные тестом входные данные позволяют проверять один сценарий до реализации смежного. В итоговой сборке игроку доступны реальные способы выполнить эти действия.
- Следовать [архитектуре](../architecture/spec.md) и [правилам проекта](../../AGENTS.md). Решения принимает логический сервер. Игровые правила и сценарии использования не зависят от Minecraft. Ввод и отображение подключаются на физическом клиенте. Через общий вход проверять оба мира, управляемое время, случайность и данные каждого участника. Первую проверку подключить вместе с первой реализуемой механикой.
- В [балансе](../balance/spec.md) различать согласованные значения, первую модель и условия примеров. Для открытых формулировок сверяться с реестром. `DEFAULT` и `REFERENCE` обозначают обратимые решения для старта. Неопределённые значения не считать утверждёнными.
- Сценарии 1–52 и [сквозной сценарий](spec.md#сквозной-сценарий-на-уровне-кода) проверять в коде без запуска Minecraft. После правок кода или ресурсов выполнить сборку и проверить JAR по правилам проекта. Отдельная приёмка поставки в игре в задачах 00.27 и 00.28 требует согласованного запуска.

### Указатель

На стыке тем один сценарий может проверяться в соседнем разделе. Перенос буров из сценария 49 проверяет [07.08](../expedition-gear/issues/08-relocate.md), дальность турелей из сценария 40 — [13.03](../research/issues/03-range.md), большинство при выборе технологии из сценария 24 — [13.01](../research/issues/01-study.md).

| Тема | Задачи | Игровые сценарии |
| --- | ---: | --- |
| [01 · Обычный мир и мир добычи](#worlds) | 4 | [№36, 44, 45, 49](../worlds/spec.md#testing-decisions) |
| [02 · Ядро и граница базы](#core) | 5 | [№1, 12, 37, 50, 51](../core/spec.md#testing-decisions) |
| [03 · Цикл осады и совместная игра](#siege-cycle) | 6 | [№2, 3, 11, 43](../siege-cycle/spec.md#testing-decisions) |
| [04 · Гибель защитников и полное поражение](#defeat) | 6 | [№13, 17, 26](../defeat/spec.md#testing-decisions) |
| [05 · Состав волн и подкрепления](#waves) | 8 | [№4, 5, 22, 38](../waves/spec.md#testing-decisions) |
| [06 · Штурм базы](#assault) | 7 | [№6, 7, 8, 9, 10](../assault/spec.md#testing-decisions) |
| [07 · Снаряжение для вылазок](#expedition-gear) | 11 | [№27, 28, 29, 30, 31, 46, 47, 48](../expedition-gear/spec.md#testing-decisions) |
| [08 · Пассивные артефакты](#artifacts) | 5 | [№33, 34, 35](../artifacts/spec.md#testing-decisions) |
| [09 · Оборонительные орудия](#weapons) | 5 | [№23, 32, 39, 40](../weapons/spec.md#testing-decisions) |
| [10 · Казна базы и магазин](#economy) | 5 | [№14, 15, 16](../economy/spec.md#testing-decisions) |
| [11 · Награды за волну и голосования](#wave-rewards) | 6 | [№24, 41, 42](../wave-rewards/spec.md#testing-decisions) |
| [12 · Постоянные награды и очки исследований](#permanent-rewards) | 7 | [№18, 19](../permanent-rewards/spec.md#testing-decisions) |
| [13 · Дерево исследований](#research) | 9 | [№20, 21](../research/spec.md#testing-decisions) |
| [14 · Интерфейс и книга «Итоги осады»](#interface) | 6 | [№25, 52](../interface/spec.md#testing-decisions) |
| [00 · Сквозные проверки](#сквозные-проверки) | 12 | [Две осады](issues/17-two-evenings.md) |
| [00 · Выпуск 1.0.0](#выпуск-100) | 6 | [Комплект](issues/29-distribution.md) |

<a id="worlds"></a>

### 01 · [Обычный мир и мир добычи](../worlds/spec.md)

- [x] [01.01 · Первая вылазка и обратный путь](../worlds/issues/01-expedition.md) · [№36](../worlds/spec.md#testing-decisions) · без блокировок
- [x] [01.02 · Обновить выработки один раз для всей команды](../worlds/issues/02-new-generation.md) · [№36, 44](../worlds/spec.md#testing-decisions) · после [01.01](../worlds/issues/01-expedition.md)
- [x] [01.03 · Пройти через готовые порталы в постоянные измерения](../worlds/issues/03-portals.md) · [№45](../worlds/spec.md#testing-decisions) · после [01.02](../worlds/issues/02-new-generation.md)
- [x] [01.04 · Завершить прерванную смену мира добычи](../worlds/issues/04-resume-swap.md) · [№44](../worlds/spec.md#testing-decisions) · после [01.02](../worlds/issues/02-new-generation.md)

<a id="core"></a>

### 02 · [Ядро и граница базы](../core/spec.md)

- [x] [02.01 · Скрафтить и установить одно неподвижное ядро](../core/issues/01-place.md) · [№1](../core/spec.md#testing-decisions) · без блокировок
- [x] [02.02 · Сохранить внешнюю часть построек при потере базы](../core/issues/02-boundary.md) · [№37](../core/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)
- [x] [02.03 · Повредить ядро через любую доступную часть](../core/issues/03-hits.md) · [№1](../core/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)
- [x] [02.04 · Оплатить ремонт материалом или монетами](../core/issues/04-repair.md) · [№12](../core/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)
- [x] [02.05 · Забрать общую добычу через ядро](../core/issues/05-storage.md) · [№50, 51](../core/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)

<a id="siege-cycle"></a>

### 03 · [Цикл осады и совместная игра](../siege-cycle/spec.md)

- [x] [03.01 · Начать объявленную волну по таймеру](../siege-cycle/issues/01-countdown.md) · [№2](../siege-cycle/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)
- [x] [03.02 · Запустить бой по общей готовности](../siege-cycle/issues/02-ready.md) · [№2, 43](../siege-cycle/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [03.03 · Отличить конец подкреплений от паузы между группами](../siege-cycle/issues/03-clear.md) · [№11](../siege-cycle/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [03.04 · Продолжить сохранённую осаду вручную](../siege-cycle/issues/04-pause.md) · [№3](../siege-cycle/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [03.05 · Дождаться следующей волны при первом входе в бой](../siege-cycle/issues/05-admission.md) · [№3](../siege-cycle/spec.md#testing-decisions), [№13](../defeat/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [03.06 · Вернуть добытчиков к началу боя](../siege-cycle/issues/06-expedition-cutoff.md) · [№2, 3](../siege-cycle/spec.md#testing-decisions) · после [03.02](../siege-cycle/issues/02-ready.md), [01.02](../worlds/issues/02-new-generation.md)

<a id="defeat"></a>

### 04 · [Гибель защитников и полное поражение](../defeat/spec.md)

- [x] [04.01 · Возродиться во время подготовки](../defeat/issues/01-ordinary-death.md) · [№26](../defeat/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [04.02 · Вернуть наблюдателя до выбора награды](../defeat/issues/02-observer.md) · [№13](../defeat/spec.md#testing-decisions) · после [03.03](../siege-cycle/issues/03-clear.md)
- [x] [04.03 · Завершить осаду при гибели команды или ядра](../defeat/issues/03-last-defender.md) · [№17](../defeat/spec.md#testing-decisions) · после [03.03](../siege-cycle/issues/03-clear.md), [02.03](../core/issues/03-hits.md)
- [x] [04.04 · Сохранить бой для отключившегося союзника](../defeat/issues/04-offline-ally.md) · [№13, 17](../defeat/spec.md#testing-decisions) · после [04.02](../defeat/issues/02-observer.md), [04.03](../defeat/issues/03-last-defender.md), [03.04](../siege-cycle/issues/04-pause.md)
- [x] [04.05 · Удалить базу и начать заново в том же мире](../defeat/issues/05-reset-base.md) · [№17](../defeat/spec.md#testing-decisions), [№37](../core/spec.md#testing-decisions) · после [04.03](../defeat/issues/03-last-defender.md), [02.02](../core/issues/02-boundary.md)
- [x] [04.06 · Применить потери участника при повторном входе](../defeat/issues/06-inventory-loss.md) · [№17](../defeat/spec.md#testing-decisions) · после [04.03](../defeat/issues/03-last-defender.md), [03.05](../siege-cycle/issues/05-admission.md)

<a id="waves"></a>

### 05 · [Состав волн и подкрепления](../waves/spec.md)

- [x] [05.01 · Объявить и вывести рядовых по бюджету сложности](../waves/issues/01-roster.md) · [№4](../waves/spec.md#testing-decisions) · после [03.01](../siege-cycle/issues/01-countdown.md)
- [x] [05.02 · Удержать объявленное направление вторжения](../waves/issues/02-invasion.md) · после [05.01](../waves/issues/01-roster.md)
- [x] [05.03 · Встретить мини-босса или босса по расписанию](../waves/issues/03-schedule.md) · [№4](../waves/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [05.04 · Провести бой с первым боссом Everdeep](../waves/issues/04-boss.md) · [№4](../waves/spec.md#testing-decisions) · после [05.03](../waves/issues/03-schedule.md)
- [x] [05.05 · Учесть лавовый ров до первой волны](../waves/issues/05-adapt.md) · [№5](../waves/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [05.06 · Отразить «Стремительный штурм»](../waves/issues/06-rush.md) · [№38](../waves/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [05.07 · Вывести резерв без превышения ста живых](../waves/issues/07-reinforcements.md) · [№22](../waves/spec.md#testing-decisions) · после [05.02](../waves/issues/02-invasion.md), [03.03](../siege-cycle/issues/03-clear.md)
- [x] [05.08 · Восстановить незавершённый выход подкрепления](../waves/issues/08-resume-reserve.md) · [№22](../waves/spec.md#testing-decisions) · после [05.07](../waves/issues/07-reinforcements.md), [03.04](../siege-cycle/issues/04-pause.md)

<a id="assault"></a>

### 06 · [Штурм базы](../assault/spec.md)

- [x] [06.01 · Отвлечь атакующего от ядра и оборвать погоню](../assault/issues/01-target.md) · [№6](../assault/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md), [02.03](../core/issues/03-hits.md)
- [x] [06.02 · Пробить преграду общими ударами](../assault/issues/02-breach.md) · [№8](../assault/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [06.03 · Сравнить обход с проломом и сообщить о проходе](../assault/issues/03-route.md) · [№7](../assault/spec.md#testing-decisions) · после [06.01](../assault/issues/01-target.md), [06.02](../assault/issues/02-breach.md)
- [x] [06.04 · Обойти видимую ловушку осторожным противником](../assault/issues/04-traps.md) · [№7](../assault/spec.md#testing-decisions) · после [06.03](../assault/issues/03-route.md)
- [x] [06.05 · Сохранить пролом и подобрать содержимое сундука](../assault/issues/05-aftermath.md) · [№9](../assault/spec.md#testing-decisions) · после [06.02](../assault/issues/02-breach.md), [03.03](../siege-cycle/issues/03-clear.md)
- [x] [06.06 · Перейти ров по мосту моба-строителя](../assault/issues/06-builder.md) · [№10](../assault/spec.md#testing-decisions) · после [06.03](../assault/issues/03-route.md), [04.05](../defeat/issues/05-reset-base.md)
- [x] [06.07 · Завершить зачистку при недоступном ядре](../assault/issues/07-stranded.md) · [№7](../assault/spec.md#testing-decisions) · после [06.03](../assault/issues/03-route.md), [05.02](../waves/issues/02-invasion.md)

<a id="expedition-gear"></a>

### 07 · [Снаряжение для вылазок](../expedition-gear/spec.md)

- [x] [07.01 · Изготовить и улучшить две сумки](../expedition-gear/issues/01-bags.md) · [№27](../expedition-gear/spec.md#testing-decisions) · без блокировок
- [x] [07.02 · Распределить добычу между сумками и инвентарём](../expedition-gear/issues/02-pickup.md) · [№28](../expedition-gear/spec.md#testing-decisions) · после [07.01](../expedition-gear/issues/01-bags.md)
- [x] [07.03 · Вернуть или потерять заполненные сумки](../expedition-gear/issues/03-bag-fate.md) · [№28](../expedition-gear/spec.md#testing-decisions), [№17](../defeat/spec.md#testing-decisions) · после [07.01](../expedition-gear/issues/01-bags.md), [01.01](../worlds/issues/01-expedition.md), [04.02](../defeat/issues/02-observer.md), [04.06](../defeat/issues/06-inventory-loss.md)
- [x] [07.04 · Пройти ручным буром камень и руду за цикл](../expedition-gear/issues/04-hand-drill.md) · [№29](../expedition-gear/spec.md#testing-decisions) · без блокировок
- [x] [07.05 · Заправить автоматический бур и получить первый слой](../expedition-gear/issues/05-auto-drill.md) · [№30](../expedition-gear/spec.md#testing-decisions) · после [02.05](../core/issues/05-storage.md)
- [x] [07.06 · Пройти смешанный слой и демонтировать бур](../expedition-gear/issues/06-mixed-layer.md) · [№30](../expedition-gear/spec.md#testing-decisions) · после [07.05](../expedition-gear/issues/05-auto-drill.md)
- [x] [07.07 · Снабжать базу во время обороны](../expedition-gear/issues/07-remote-drill.md) · [№48](../expedition-gear/spec.md#testing-decisions) · после [07.05](../expedition-gear/issues/05-auto-drill.md), [03.04](../siege-cycle/issues/04-pause.md)
- [x] [07.08 · Перенести буры после победы и потерять при поражении](../expedition-gear/issues/08-relocate.md) · [№49](../worlds/spec.md#testing-decisions) · после [07.05](../expedition-gear/issues/05-auto-drill.md), [01.03](../worlds/issues/03-portals.md), [04.03](../defeat/issues/03-last-defender.md)
- [x] [07.09 · Перекрыть выбранную лаву охладителем](../expedition-gear/issues/09-cooler.md) · [№31](../expedition-gear/spec.md#testing-decisions) · без блокировок
- [x] [07.10 · Взлететь в джетпаке вместо нагрудника](../expedition-gear/issues/10-jetpack.md) · [№46, 47](../expedition-gear/spec.md#testing-decisions) · без блокировок
- [x] [07.11 · Восстановить тягу на опоре](../expedition-gear/issues/11-charge.md) · [№47](../expedition-gear/spec.md#testing-decisions) · после [07.10](../expedition-gear/issues/10-jetpack.md)

<a id="artifacts"></a>

### 08 · [Пассивные артефакты](../artifacts/spec.md)

- [x] [08.01 · Носить одно перо лёгкости в любой сумке](../artifacts/issues/01-feather.md) · [№34](../artifacts/spec.md#testing-decisions) · после [07.01](../expedition-gear/issues/01-bags.md)
- [x] [08.02 · Защититься от стрел, огня и лавы](../artifacts/issues/02-wards.md) · [№33](../artifacts/spec.md#testing-decisions) · после [08.01](../artifacts/issues/01-feather.md)
- [x] [08.03 · Ускорить ходьбу и бег кольцом ветра](../artifacts/issues/03-wind.md) · после [08.01](../artifacts/issues/01-feather.md)
- [x] [08.04 · Совместить кольца горняка и старателя](../artifacts/issues/04-series.md) · [№35](../artifacts/spec.md#testing-decisions) · после [08.01](../artifacts/issues/01-feather.md), [07.04](../expedition-gear/issues/04-hand-drill.md)
- [x] [08.05 · Сохранить прочность талисманом мастера](../artifacts/issues/05-talisman.md) · после [08.01](../artifacts/issues/01-feather.md), [07.04](../expedition-gear/issues/04-hand-drill.md)

<a id="weapons"></a>

### 09 · [Оборонительные орудия](../weapons/spec.md)

- [x] [09.01 · Защитить подход арбалетной турелью](../weapons/issues/01-turret.md) · [№39](../weapons/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [09.02 · Разбить группу камнемётом](../weapons/issues/02-launcher.md) · [№23](../weapons/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [09.03 · Довести выпущенный снаряд до первого столкновения](../weapons/issues/03-projectiles.md) · [№23, 39](../weapons/spec.md#testing-decisions) · после [09.01](../weapons/issues/01-turret.md), [09.02](../weapons/issues/02-launcher.md)
- [x] [09.04 · Задержать противника поршневым отбойником](../weapons/issues/04-pusher.md) · [№23](../weapons/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [09.05 · Сравнить оборону ворот с игроком и орудиями](../weapons/issues/05-benchmark.md) · [№32](../weapons/spec.md#testing-decisions) · после [09.03](../weapons/issues/03-projectiles.md), [09.04](../weapons/issues/04-pusher.md), [06.03](../assault/issues/03-route.md), [05.07](../waves/issues/07-reinforcements.md)

<a id="economy"></a>

### 10 · [Казна базы и магазин](../economy/spec.md)

- [x] [10.01 · Зачислить заработок всей команде](../economy/issues/01-income.md) · [№14](../economy/spec.md#testing-decisions), [№22](../waves/spec.md#testing-decisions) · после [05.01](../waves/issues/01-roster.md)
- [x] [10.02 · Купить припасы у ядра во время подготовки](../economy/issues/02-purchase.md) · [№15, 16](../economy/spec.md#testing-decisions) · после [02.01](../core/issues/01-place.md)
- [x] [10.03 · Открыть товары самостоятельной добычей и крафтом](../economy/issues/03-unlock.md) · [№15](../economy/spec.md#testing-decisions) · после [10.02](../economy/issues/02-purchase.md)
- [x] [10.04 · Открыть товар при доставке буром](../economy/issues/04-drill-stock.md) · [№15](../economy/spec.md#testing-decisions) · после [10.03](../economy/issues/03-unlock.md), [07.05](../expedition-gear/issues/05-auto-drill.md)
- [x] [10.05 · Разделить последние монеты между покупкой и ремонтом](../economy/issues/05-contention.md) · [№16](../economy/spec.md#testing-decisions) · после [10.02](../economy/issues/02-purchase.md), [02.04](../core/issues/04-repair.md)

<a id="wave-rewards"></a>

### 11 · [Награды за волну и голосования](../wave-rewards/spec.md)

- [x] [11.01 · Выбрать одну награду после победы](../wave-rewards/issues/01-vote.md) · [№24, 42](../wave-rewards/spec.md#testing-decisions) · после [03.03](../siege-cycle/issues/03-clear.md)
- [x] [11.02 · Сохранить право голоса при возвращении](../wave-rewards/issues/02-electorate.md) · [№24](../wave-rewards/spec.md#testing-decisions), [№13](../defeat/spec.md#testing-decisions) · после [11.01](../wave-rewards/issues/01-vote.md), [04.02](../defeat/issues/02-observer.md), [03.04](../siege-cycle/issues/04-pause.md)
- [x] [11.03 · Повторно увеличить здоровье команды и ядра](../wave-rewards/issues/03-health.md) · [№41](../wave-rewards/spec.md#testing-decisions) · после [11.01](../wave-rewards/issues/01-vote.md), [04.03](../defeat/issues/03-last-defender.md)
- [x] [11.04 · Усилить стоящие и новые укрепления](../wave-rewards/issues/04-walls.md) · после [11.01](../wave-rewards/issues/01-vote.md), [06.02](../assault/issues/02-breach.md)
- [x] [11.05 · Усилить попадания команды по волне](../wave-rewards/issues/05-damage.md) · после [11.01](../wave-rewards/issues/01-vote.md), [09.03](../weapons/issues/03-projectiles.md)
- [x] [11.06 · Снизить стоимость ремонта за монеты](../wave-rewards/issues/06-discount.md) · после [11.01](../wave-rewards/issues/01-vote.md), [02.04](../core/issues/04-repair.md)

<a id="permanent-rewards"></a>

### 12 · [Постоянные награды и очки исследований](../permanent-rewards/spec.md)

- [x] [12.01 · Различить гибель босса и первую победу мира](../permanent-rewards/issues/01-first-boss.md) · [№19](../permanent-rewards/spec.md#testing-decisions) · после [05.03](../waves/issues/03-schedule.md), [03.03](../siege-cycle/issues/03-clear.md)
- [x] [12.02 · Выбрать постоянную награду даже при раннем поражении](../permanent-rewards/issues/02-choice.md) · [№18](../permanent-rewards/spec.md#testing-decisions) · после [04.03](../defeat/issues/03-last-defender.md), [11.01](../wave-rewards/issues/01-vote.md)
- [x] [12.03 · Получить отдельный выбор за каждого босса](../permanent-rewards/issues/03-consecutive.md) · [№18, 19](../permanent-rewards/spec.md#testing-decisions) · после [12.01](../permanent-rewards/issues/01-first-boss.md), [12.02](../permanent-rewards/issues/02-choice.md)
- [x] [12.04 · Довести до конца прерванную выдачу](../permanent-rewards/issues/04-resume-choice.md) · [№18](../permanent-rewards/spec.md#testing-decisions) · после [12.03](../permanent-rewards/issues/03-consecutive.md)
- [x] [12.05 · Изготовить заново открытые орудия](../permanent-rewards/issues/05-weapons.md) · [№18](../permanent-rewards/spec.md#testing-decisions) · после [12.02](../permanent-rewards/issues/02-choice.md), [09.01](../weapons/issues/01-turret.md), [09.02](../weapons/issues/02-launcher.md), [09.04](../weapons/issues/04-pusher.md)
- [x] [12.06 · Открывать автоматический бур и артефакты](../permanent-rewards/issues/06-equipment.md) · [№18](../permanent-rewards/spec.md#testing-decisions) · после [12.02](../permanent-rewards/issues/02-choice.md), [07.05](../expedition-gear/issues/05-auto-drill.md), [08.02](../artifacts/issues/02-wards.md), [08.03](../artifacts/issues/03-wind.md), [08.04](../artifacts/issues/04-series.md), [08.05](../artifacts/issues/05-talisman.md)
- [x] [12.07 · Добавить скидку в будущие голосования](../permanent-rewards/issues/07-unlock-discount.md) · [№18](../permanent-rewards/spec.md#testing-decisions) · после [12.02](../permanent-rewards/issues/02-choice.md), [11.06](../wave-rewards/issues/06-discount.md)

<a id="research"></a>

### 13 · [Дерево исследований](../research/spec.md)

- [x] [13.01 · Изучить технологию большинством голосов](../research/issues/01-study.md) · [№20](../research/spec.md#testing-decisions), [№24](../wave-rewards/spec.md#testing-decisions) · после [11.01](../wave-rewards/issues/01-vote.md)
- [x] [13.02 · Открыть вторую технологию по всем предпосылкам](../research/issues/02-branches.md) · [№20](../research/spec.md#testing-decisions) · после [13.01](../research/issues/01-study.md)
- [x] [13.03 · Достать дальнюю цель турелью](../research/issues/03-range.md) · [№40](../weapons/spec.md#testing-decisions) · после [13.01](../research/issues/01-study.md), [09.01](../weapons/issues/01-turret.md)
- [x] [13.04 · Назначить приоритет босса отдельной турели](../research/issues/04-targeting.md) · [№39](../weapons/spec.md#testing-decisions) · после [13.02](../research/issues/02-branches.md), [09.01](../weapons/issues/01-turret.md)
- [x] [13.05 · Подать стрелы из соседней воронки](../research/issues/05-hopper.md) · [№39](../weapons/spec.md#testing-decisions) · после [13.02](../research/issues/02-branches.md), [09.01](../weapons/issues/01-turret.md)
- [x] [13.06 · Сложить усиление стен и здоровья ядра](../research/issues/06-fortify.md) · после [13.01](../research/issues/01-study.md), [11.03](../wave-rewards/issues/03-health.md), [11.04](../wave-rewards/issues/04-walls.md)
- [x] [13.07 · Повысить эффективность ремонта в бою](../research/issues/07-field-repair.md) · [№12](../core/spec.md#testing-decisions) · после [13.02](../research/issues/02-branches.md), [02.04](../core/issues/04-repair.md)
- [x] [13.08 · Купить увеличенные партии хлеба и стрел](../research/issues/08-supplies.md) · после [13.02](../research/issues/02-branches.md), [10.02](../economy/issues/02-purchase.md)
- [x] [13.09 · Вернуться из вылазки к действующему ядру](../research/issues/09-return.md) · [№21](../research/spec.md#testing-decisions) · после [13.02](../research/issues/02-branches.md), [01.01](../worlds/issues/01-expedition.md)

<a id="interface"></a>

### 14 · [Интерфейс и книга «Итоги осады»](../interface/spec.md)

- [ ] [14.01 · Увидеть объявление волны из шахты и подтвердить готовность](../interface/issues/01-briefing.md) · [№2](../siege-cycle/spec.md#testing-decisions) · после [03.06](../siege-cycle/issues/06-expedition-cutoff.md), [05.01](../waves/issues/01-roster.md)
- [ ] [14.02 · Отличить подкрепления от победы и заметить повреждения](../interface/issues/02-combat.md) · [№22](../waves/spec.md#testing-decisions) · после [05.07](../waves/issues/07-reinforcements.md), [02.03](../core/issues/03-hits.md)
- [ ] [14.03 · Показать личный статус и причину отказа](../interface/issues/03-access.md) · [№3](../siege-cycle/spec.md#testing-decisions) · после [04.04](../defeat/issues/04-offline-ally.md), [03.05](../siege-cycle/issues/05-admission.md)
- [ ] [14.04 · Найти и забрать материал после пересортировки](../interface/issues/04-storage-search.md) · [№52](../interface/spec.md#testing-decisions), [№51](../core/spec.md#testing-decisions) · после [02.05](../core/issues/05-storage.md)
- [ ] [14.05 · Сделать выбор на общем экране голосования](../interface/issues/05-ballots.md) · [№24](../wave-rewards/spec.md#testing-decisions) · после [11.02](../wave-rewards/issues/02-electorate.md), [12.03](../permanent-rewards/issues/03-consecutive.md), [13.02](../research/issues/02-branches.md)
- [ ] [14.06 · Открыть и перечитать «Итоги осады»](../interface/issues/06-book.md) · [№25](../interface/spec.md#testing-decisions), [№19](../permanent-rewards/spec.md#testing-decisions) · после [10.01](../economy/issues/01-income.md), [12.03](../permanent-rewards/issues/03-consecutive.md)

### Сквозные проверки

- [ ] [00.12 · Загрузить осаду с её исходными параметрами](issues/12-restore.md) · после [03.04](../siege-cycle/issues/04-pause.md), [05.06](../waves/issues/06-rush.md)
- [ ] [00.13 · Сопоставить добычу за короткую и длинную вылазки](issues/13-yield.md) · после [07.02](../expedition-gear/issues/02-pickup.md), [07.06](../expedition-gear/issues/06-mixed-layer.md), [08.04](../artifacts/issues/04-series.md), [08.05](../artifacts/issues/05-talisman.md)
- [ ] [00.14 · Измерить угрозу защитнику и ядру на одинаковых подходах](issues/14-first-hit.md) · после [05.04](../waves/issues/04-boss.md), [06.03](../assault/issues/03-route.md)
- [ ] [00.15 · Проверить, на что хватит одной вылазки и дохода](issues/15-defence-cost.md) · после [00.13](issues/13-yield.md), [00.14](issues/14-first-hit.md), [09.05](../weapons/issues/05-benchmark.md), [10.01](../economy/issues/01-income.md), [10.04](../economy/issues/04-drill-stock.md), [11.06](../wave-rewards/issues/06-discount.md)
- [ ] [00.16 · Сравнить открытия после ранних и длинных осад](issues/16-progress.md) · после [00.15](issues/15-defence-cost.md), [12.03](../permanent-rewards/issues/03-consecutive.md), [12.05](../permanent-rewards/issues/05-weapons.md), [12.06](../permanent-rewards/issues/06-equipment.md), [12.07](../permanent-rewards/issues/07-unlock-discount.md), [13.02](../research/issues/02-branches.md)
- [ ] [00.17 · Пройти сквозной сценарий двух игроков за две осады](issues/17-two-evenings.md) · [№43](../siege-cycle/spec.md#testing-decisions) · после [03.06](../siege-cycle/issues/06-expedition-cutoff.md), [04.02](../defeat/issues/02-observer.md), [04.05](../defeat/issues/05-reset-base.md), [04.06](../defeat/issues/06-inventory-loss.md), [10.05](../economy/issues/05-contention.md), [12.04](../permanent-rewards/issues/04-resume-choice.md), [13.09](../research/issues/09-return.md), [14.06](../interface/issues/06-book.md)
- [ ] [00.18 · Отразить сороковую волну при работе буров](issues/18-load.md) · после [05.08](../waves/issues/08-resume-reserve.md), [06.03](../assault/issues/03-route.md), [07.07](../expedition-gear/issues/07-remote-drill.md), [07.08](../expedition-gear/issues/08-relocate.md), [09.03](../weapons/issues/03-projectiles.md)
- [ ] [00.19 · Восстановить поколение, добычу и награды после сбоя](issues/19-recover.md) · [№44](../worlds/spec.md#testing-decisions) · после [01.04](../worlds/issues/04-resume-swap.md), [07.08](../expedition-gear/issues/08-relocate.md), [12.04](../permanent-rewards/issues/04-resume-choice.md)
- [ ] [00.20 · Донести добычу через порталы до начала боя](issues/20-lava-run.md) · после [01.03](../worlds/issues/03-portals.md), [04.01](../defeat/issues/01-ordinary-death.md), [07.03](../expedition-gear/issues/03-bag-fate.md), [07.09](../expedition-gear/issues/09-cooler.md), [07.11](../expedition-gear/issues/11-charge.md), [08.02](../artifacts/issues/02-wards.md), [08.03](../artifacts/issues/03-wind.md), [14.01](../interface/issues/01-briefing.md)
- [ ] [00.21 · Выдержать штурм перестроенных укреплений](issues/21-second-line.md) · после [05.05](../waves/issues/05-adapt.md), [06.04](../assault/issues/04-traps.md), [06.05](../assault/issues/05-aftermath.md), [06.06](../assault/issues/06-builder.md), [06.07](../assault/issues/07-stranded.md), [14.02](../interface/issues/02-combat.md)
- [ ] [00.22 · Отразить босса с изученными технологиями](issues/22-combined-defence.md) · после [11.05](../wave-rewards/issues/05-damage.md), [13.03](../research/issues/03-range.md), [13.04](../research/issues/04-targeting.md), [13.05](../research/issues/05-hopper.md), [13.06](../research/issues/06-fortify.md), [13.07](../research/issues/07-field-repair.md), [13.08](../research/issues/08-supplies.md), [13.09](../research/issues/09-return.md)
- [ ] [00.23 · Сверить действия двух клиентов при смене осады](issues/23-rejoin.md) · [№51](../core/spec.md#testing-decisions) · после [14.03](../interface/issues/03-access.md), [14.04](../interface/issues/04-storage-search.md), [14.05](../interface/issues/05-ballots.md), [00.12](issues/12-restore.md)

### Выпуск 1.0.0

- [ ] [00.24 · Проверить доступность предметов и оформление в сборке](issues/24-content.md) · после [01.01](../worlds/issues/01-expedition.md), [05.04](../waves/issues/04-boss.md), [07.09](../expedition-gear/issues/09-cooler.md), [07.10](../expedition-gear/issues/10-jetpack.md), [10.05](../economy/issues/05-contention.md), [12.05](../permanent-rewards/issues/05-weapons.md), [12.06](../permanent-rewards/issues/06-equipment.md), [13.01](../research/issues/01-study.md), [14.06](../interface/issues/06-book.md)
- [ ] [00.25 · Подготовить инструкцию игроку и владельцу сервера](issues/25-guide.md) · без блокировок
- [ ] [00.26 · Собрать проверяемый кандидат Everdeep 1.0.0](issues/26-candidate.md) · после [00.16](issues/16-progress.md), [00.17](issues/17-two-evenings.md), [00.18](issues/18-load.md), [00.19](issues/19-recover.md), [00.20](issues/20-lava-run.md), [00.21](issues/21-second-line.md), [00.22](issues/22-combined-defence.md), [00.23](issues/23-rejoin.md), [00.24](issues/24-content.md)
- [ ] [00.27 · Проверить установку кандидата в одиночной игре](issues/27-single-player.md) · после [00.26](issues/26-candidate.md)
- [ ] [00.28 · Проверить установку на выделенном сервере с двумя игроками](issues/28-dedicated.md) · после [00.26](issues/26-candidate.md)
- [ ] [00.29 · Подготовить проверенный комплект Everdeep 1.0.0 к распространению](issues/29-distribution.md) · после [00.25](issues/25-guide.md), [00.27](issues/27-single-player.md), [00.28](issues/28-dedicated.md)

## Decisions so far

[Результаты обсуждений](map.md#decisions-so-far) определяют исходные правила. Сюда добавлять выводы выполненных задач выпуска со ссылкой на каждую задачу.

- [02.01](../core/issues/01-place.md) · Одно ядро и одна оплата при двух подтверждениях. В сценарии 1 проверены замена порталом, подтверждение по той же грани и защита от автоповтора с задержкой Shift.

- [03.01](../siege-cycle/issues/01-countdown.md) · Один старт по таймеру. Данные каждого игрока сверены на волнах 1, 2, 6, 11. Проверены скрытый чат и сохранение района обороны при уходе в Край.

- [03.03](../siege-cycle/issues/03-clear.md) · Зачистка учитывает резерв и живых противников во всех измерениях. Выбор один на команду. Награда сохраняется и при возвращении через титры после начала следующей волны.

- [02.03](../core/issues/03-hits.md) · Один удар по доступной части уменьшает общий запас один раз. Посторонняя цель не отменяет удар, повтор в том же интервале исключён и после загрузки.

- [04.03](../defeat/issues/03-last-defender.md) · При потере команды или ядра наступает одно поражение. Оба исхода отменяют атаки, включая скрытые и повторно загруженные сущности.

- [02.02](../core/issues/02-boundary.md) · Проверены внешние запасы, составные части построек и переносы. Тест серверного адаптера обнаруживает побочное оповещение внешнего компаратора при сносе сундука.

- [04.05](../defeat/issues/05-reset-base.md) · Сброс сохраняет внешний дом и историю мира. Проверены перенос после загрузки, снятие старых сердец и повторный вход без дополнительного лечения.

- [01.01](../worlds/issues/01-expedition.md) · Двое используют общую площадку и видят выработку до и после установки ядра. Проверены личные входы, отказ смены точки возрождения в шахте и ожидание запасной площадки.

- [01.02](../worlds/issues/02-new-generation.md) · После каждого исхода у команды одна новая шахта. Пока погибший ждёт возрождения, сервер проверяет перевод его соединения в Верхний мир и открывает шахту для союзника. Внешний дом сохраняется при сносе базы.

- [01.03](../worlds/issues/03-portals.md) · Шахта открывается с двумя доступными порталами. Пока граница мира мешает открыть вход, доступные блоки порталов продолжают восстанавливаться.

- [01.04](../worlds/issues/04-resume-swap.md) · При восстановлении сохраняются точка постройки и итог боя. Номер возврата привязан к поражению самого участника, для выхода используем его последний вход.

- [02.04](../core/issues/04-repair.md) · Одна оплата при одновременном ремонте с 950 до 1000. Удержание ПКМ и восстановление противников старого боя сохраняют первое подтверждение. Проверены все 12 сочетаний платы и эффективности.

- [02.05](../core/issues/05-storage.md) · Оба игрока делят 100 на 64 и 36. Повтор не тратит запас. Проверены частичная выдача, оба исхода и Shift + ПКМ с блоком во второй руке.

- [03.02](../siege-cycle/issues/02-ready.md) · Общая готовность и таймер дают один старт. Проверены отзыв на последнем тике перед волнами 2, 6 и 11, потеря готовности при выходе и смерти, закрытие действий при нуле.

- [03.04](../siege-cycle/issues/04-pause.md) · Выход последнего живого останавливает осаду до ручного продолжения, в том числе когда союзник ждёт возрождения. Этап и остаток видны и при скрытом чате.

- [03.05](../siege-cycle/issues/05-admission.md) · Новичок смотрит текущий бой, пропускает выбор награды и вступает со следующей волны. Проверены личные статусы и восстановление после паузы. Учтены принудительный режим сервера при входе, мгновенное сообщение о гибели и вход после пропущенного поражения.

- [03.06](../siege-cycle/issues/06-expedition-cutoff.md) · Оба способа старта возвращают добытчиков к их входам с вещами. Пауза, другая волна и смена поколения исключают перенос по устаревшему запросу. После входа на паузе сервер возвращает добытчика при продолжении. При недоступном входе за границей мира проверяет общую точку появления. Рассылка предшествует переносу. Пауза останавливает и рассылку, и создание запасного выхода. Гибель отменяет перенос, повторная пауза сохраняет заморозку.

- [04.01](../defeat/issues/01-ordinary-death.md) · Обычное возрождение сохраняет результат правил мира, показывает текущий этап и при нуле запускает одну ожидающую волну. При возрождении после поражения виден последний итог, обновление того же выбора сохраняет закрытие через Esc.

- [04.02](../defeat/issues/02-observer.md) · Погибший наблюдает с сохранением вещей. Выбор ждёт безопасного возвращения подключённых наблюдателей. Сверяем записи мира и игрока по номеру боя, новой гибели и ранее полученным исходам. Пропущенное возрождение после потери ядра завершается безопасным переносом. Старые сохранения проверены на данных трёх прежних сборок. При откате до установки ядра возвращаем наблюдателя с вещами к безопасной точке появления.

- [04.04](../defeat/issues/04-offline-ally.md) · При живом союзнике вне сети наблюдатель ждёт ручного продолжения. Удар в момент гибели последнего защитника в сети ещё может разрушить ядро. Вход и выход после гибели до конца тика не отменяют удар и ручное продолжение. Вход учитываем до окончания загрузки противников старого боя. До пересчёта оба видят свои статусы без числа противников.

- [04.06](../defeat/issues/06-inventory-loss.md) · Потеря учитывает участие за всю осаду. Сверка при входе сохраняет новые вещи и защищает тех, кто ещё ждал допуска. При входе с разрушенным ядром списание предшествует синхронизации. Переполнение при закрытии меню погибшего остаётся у него до исхода. Перезапуск сохраняет подтверждение на паузе. Участие учитывается и во время смены мира добычи. Ручное продолжение подготовки фиксирует допуск. Принудительное закрытие меню не оставляет оплату маяка на земле. Смена режима даёт участие сразу после успешного перехода при открытой подготовке. Вход только на паузе или при нуле до боя его не даёт. Временная позиция до возврата из старой шахты не даёт участия. До переноса показываем загрузку, при более раннем старте включаем зрителя. Число игроков в объявлении совпадает с допуском. Во время загрузки оба канала показывают статус, выбор награды закрывается по итогам, а личный допуск обновляется отдельно. Окончание выбора передаётся однократно. На паузе смена режима обновляет право продолжения. Отмена восстановления режима не скрывает следующую успешную смену режима. Успешное автоматическое восстановление режима при доставке объявления тоже сразу учитывает участие.

- [05.01](../waves/issues/01-roster.md) · Вид каждого рядового выбирается за одно очко при объявлении. Сохранённые группы определяют выход зомби, скелетов и пауков после входа и загрузки. Вход, загрузка и выход на волнах 1 и 48 проверены независимо от численных примеров баланса. Численные примеры сверены с фактическим объявлением при установке и после голосования.

- [05.02](../waves/issues/02-invasion.md) · Верхний мир сохраняет направление и позицию портала. Перекрытый выход сдвигается на ближайшее свободное место той же стороны. Весь объём выхода проверяется на жидкость и занятость после загрузки сущностей участка. До объявления проверяем занятость с учётом соседних чанков. При задержке всех площадок сохраняем разметку ядра или завершённый выбор награды. Эффект и название награды приходят сразу, даже когда объявление следующей волны ждёт загрузки. Доставка результата проверена с разным размером бонуса и после ручного продолжения.

- [05.03](../waves/issues/03-schedule.md) · Первым выходит мини-босс из рядовых либо отдельный осадный голем на десятой волне и затем через десять. Сохранённая роль и порядковый номер выхода исключают повтор.

- [05.04](../waves/issues/04-boss.md) · Осадный голем предупреждает об ударной волне. Укрытие и выход за радиус помогают избежать толчка. Пауза сохраняет заряд, гибель босса прекращает удары. Откат времени мира сохраняет остаток заряда, ремонт ядра не вытесняет предупреждение. Личный индикатор над прицелом оставляет сводку и сообщения о ремонте в строке действий.

- [05.05](../waves/issues/05-adapt.md) · Ров на объявляемом подходе повышает шанс огнестойкого зомби до 40%. Изменения после объявления влияют на следующий подбор. Подтверждённое пересечение учитывается и при неполной загрузке остальных участков. У границы радиуса учитываем, поместятся ли оба источника. Повторный подбор после голосования следует тому же правилу.

- [05.06](../waves/issues/06-rush.md) · «Стремительный штурм» объявляется с обычной волной. Выпавшие +20% к скорости сохраняются при перезаходе и распространяются на подкрепления.

- [05.07](../waves/issues/07-reinforcements.md) · На волне 48 выходят 100 из 102, каждую потерю до конца резерва пополняем на ближайшем активном тике. Учитываем гибель во время выхода, паузу и повторные события. Победа после зачистки всей волны. При поиске площадки также исключены выход на паузе и повторное заполнение при проверке загрузки.

- [05.08](../waves/issues/08-resume-reserve.md) · После паузы на волне 48 одно место занимает один противник. Выгрузка не меняет остаток. При исчезновении живого моба возвращаем его UUID и состояние. Перед записью осады или чанка обновляем метку изменившегося снимка. Сверяем присутствие, измерение и независимую метку, чтобы прежняя копия после отката не вернула погибшего и не отменила ранение.

- [06.01](../assault/issues/01-target.md) · В сценарии 6 защитник отвлекает противника в радиусах 16 и 64. При потере цели моб возвращается к ядру. Скелет ищет кратчайший путь до позиции для выстрела. Цель указана в имени моба для обоих игроков. При остановке сбрасываем и отложенный путь, и цель подъёма паука. Учтена высота полублоков и точный подход к защитнику. В прыжке сохраняем действующий путь только для прежней цели. При отказе навигации отменяем отложенную перестройку, чтобы сохранить маршрут на следующем тике. Во время погони пересчитываем путь вместе с приказом раз в секунду.

- [06.02](../assault/issues/02-breach.md) · Совместный пролом расходует один удар каждого противника и один раз убирает блок без материалов. Проверены сценарий 8, трещины, замена блока, оба исхода и сохранение 9. После 86c0e04 учтены тонкие преграды, верхний ряд у ядра и потеря опоры соседями. Отдельно проверена отправка трещин двум получателям. После 85ebf52 досягаемость проверяется у первой коллизии. При потере опоры учтены основание поршня, боковая ветка хоруса и падающий песок. После 6779eba учтены одновременный контакт, подозрительный песок и сталактит. Разборка лесов игроком не считается результатом соседнего пролома. После 5d071fb для лесов проверяются фактические связи с опорами, в том числе при нескольких изменениях за один тик. После 53c4360 обновляем расстояния по всему пути до уцелевшей опоры, включая поставленную в тик пролома. После a0bc1a6 проверяем опоры всего связанного настила, в том числе у первого блока следующего пролёта и на развилке. После 01c723c учитываем опоры, появившиеся при проломе, и исключаем запросы креплений посторонних блоков при поиске лесов. После d85d1ce сохраняем падение песка над разрушаемым настилом без запросов креплений факелов за границей чанка.

- [06.03](../assault/issues/03-route.md) · У преграды противники сравнивают обход с проломом, учитывают удары продолжающих атаку и сообщают соседям в радиусе 16 об открытом пути. При закрытии прохода заново выбирают маршрут. После b61a831 учитываем возврат атакующего, равенство с погрешностью и поворот вдоль стены. Проверены пакеты обоим защитникам. После aca8f35 для сообщения достаточно увидеть вход. Допуск применяем только при сравнении лучших времён обхода и пролома. После b29a7cd сохраняем подход через видимый вход, даже когда в месте поворота есть другая дорога. После 692b409 исключили петлю у двери на спуске. Для обхода достаточно видеть одну из клеток прохода в ряду преграды. После ab1ed90 исключили повторный шаг в ту же клетку и сохранили независимые подходы к видимому проходу. После 6610491 проводим поперечный ряд по направлению к ядру даже при боковом касании двери. После 88a5080 при ударе с места учитываем движение тела через ряд, чтобы бедрок рядом с дверью не исключал доступный пролом. После a1a89e8 исключили из пролома части ядра, блоки за контактом с ядром при ударе с места и касание ребра без пересечения. После abccb6c применяем допуск ко всем контактам с ядром. У двери единая прочность и общий урон с разных высот. После e9245f0 остановили боковой поиск у ядра и объединили отправку трещин обеих половин двери на границе радиуса. После 232f7c4 сбрасываем старый обход, если можно прямо идти к ядру. Сохраняем обычный путь к ядру при повторном приказе. После 1c14972 при прыжке защищаем путь к ядру от немедленного и отложенного пересчёта при изменении соседнего блока. После 8bae4da отложили остановку до применения выбранного пути или удара.

- [06.04](../assault/issues/04-traps.md) · Скелет учитывает видимую плиту или растяжку при выборе прохода и позиции для выстрела. Зомби и пауки игнорируют опасность. Предварительный штраф 4 секунды влияет только на оценку маршрута. После 279e45f скелет учитывает растяжку на высоте головы перед спуском.

- [06.05](../assault/issues/05-aftermath.md) · После победы прочность уцелевших восстановлена, проломы остаются. Из обычного сундука выпадает только содержимое. После успешного пролома шалкерового ящика отдельно высыпаем его запасы. Защитники могут подобрать вещи до и после победы. После 51dfb0f проверяем снятие трещин через обработчик исхода, место выпадения содержимого ящика и независимость восстановления от величины удара. После b1c8761 тест учитывает изменение интервала удара.

- [06.06](../assault/issues/06-builder.md) · С волны 6 один оплаченный зомби при наличии строит мосты и лестницы при выигрыше времени. Уцелевшие опоры остаются до разбора без добычи или полного поражения. Пролом учитывается на всех рядах рва. Просвет над местом отталкивания проверяется до каждого оставшегося прыжка. Учли совместный пролом на дне под будущим мостом.

- [06.07](../assault/issues/07-stranded.md) · Перед недоступным ядром враг ждёт и пересматривает путь. Из замкнутой полости возвращается к выходу с прежним здоровьем без выплаты и ложной победы. Путь в свою клетку на крыше ядра больше не мешает возвращению. Проверили остановку навигации после возврата и выбор доступного обхода через общую регистрацию приказов.

- [07.01](../expedition-gear/issues/01-bags.md) · Две сумки открываются из обеих рук. Четыре улучшения расширяют каждую на 36 ячеек с сохранением содержимого. Вложение хранилищ запрещено. Выдача обоих рецептов с первого тика работает по условию скрытого достижения. Повторное открытие проверено из двух слотов владельца.

- [07.02](../expedition-gear/issues/02-pickup.md) · Уголь, рудное сырьё и самоцветы идут в шахтёрские сумки по порядку слотов, затем в инвентарь. Остаток остаётся на земле. Открытая сумка получает добычу в свои текущие ячейки. В творческом режиме сервер напрямую обновляет изменённые слоты владельца при подборе. При переносе после смены вкладки обновляем и снимок ячейки для следующего клика, чтобы на сервере не оставалась копия.

- [07.03](../expedition-gear/issues/03-bag-fate.md) · При переходах и победе обе заполненные сумки остаются в исходных слотах. При поражении сумки и отложенные вещи удаляются до показа инвентаря даже при позднем входе. Проверяем выдачу с курсора и повторно открываем обе сумки после серверной отправки личного меню.

- [07.04](../expedition-gear/issues/04-hand-drill.md) · Ручной бур по ПКМ обрабатывает 3×3 в плоскости грани за время самого долгого доступного блока. Базовый расход равен числу добытых блоков. Улучшение сохраняет износ. После проверки 13f4c94 износ учитывается по факту, результат под прицелом не вытесняется таймером осады. Проверены обе очередности пересечения проходок.

- [07.05](../expedition-gear/issues/05-auto-drill.md) · Автоматический бур работает от угля в мире добычи. На сплошном камне за 15 минут крайние ступени добывают 135 и 3 630 блоков. Результат сразу доступен у ядра, остаток угля и незавершённый слой сохраняются. Исправлены заправка из второй руки и преждевременное списание предмета на клиенте при одновременной установке. От двух событий одного нажатия расходуется одна стопка. ПКМ по буровой установке с запасным ядром передаётся блоку.

- [07.06](../expedition-gear/issues/06-mixed-layer.md) · Автоматический бур пропускает воздух и продолжает работу рядом с преградой. Снятие игроком возвращает устройство, целый уголь и неизрасходованную долю на предмете. Уточнены остановка столбца с первого обнаружения преграды, ожидание загрузки всего сечения и округление времени дробной твёрдости.

- [07.07](../expedition-gear/issues/07-remote-drill.md) · После ухода команды автоматический бур запрашивает чанки всего сечения. В бою оба защитника видят 1 000 064 булыжника и алмаз. Пауза и загрузка сохраняют остаток времени и топлива. После подтверждения отсутствия блока старый участок больше не удерживается, в том числе при неполной загрузке соседей.

- [07.08](../expedition-gear/issues/08-relocate.md) · После победы сервер переносит буры с топливом, записывает места до установки и сообщает координаты один раз каждому участнику. При нехватке места проверяет совместимые варианты сначала с сохранением пригодных исходных столбцов, затем для всех буров. При поражении устройства и материалы теряются. При изменении осмотренной поверхности сервер проверяет ещё и ранее отклонённые места до записи плана. Внешний вход приостанавливает перенос и отменяет незаписанный выбор мест. Учитываются оба списка игроков и успешный возврат до проверки списков. Отклонённый демонтаж сохраняет очерёдность. При возврате наблюдателя и после поражения временный поиск также сбрасывается. Отказ снять бур без опоры отменяет и поиск замены для его соседа.

- [07.09](../expedition-gear/issues/09-cooler.md) · Сценарий 31. Сервер превращает в камень один выбранный источник или поток. Расход сохраняется при улучшении, остаток виден владельцу.

- [07.10](../expedition-gear/issues/10-jetpack.md) · Джетпак вместо нагрудника даёт подъём на 16–64 блока. Сервер управляет высотой и расходом, игрок видит оставшиеся секунды. Рецепт и характеристики предварительные. Повторный импульс сохраняется до подтверждения предыдущей высоты, обычный телепорт обрывает тягу. При частых включениях подтверждаются отдельные шаги подъёма без телепортации и блокировки горизонтального управления. Серверный тик проверен при замене надетого джетпака, с задержкой и потерей подтверждения высоты. ПКМ проверен для обеих рук.

- [07.11](../expedition-gear/issues/11-charge.md) · Надетый джетпак полностью заряжается за 8–16 секунд на опоре. Смена мира и повторный вход сохраняют прогресс. Для подъёма из получасовой выработки без посадки нужны две старшие редкости. В сценарии 47 проверены сохранение надетой вещи и ожидание выхода через серверный тик и рабочие компоненты.

- [08.01](../artifacts/issues/01-feather.md) · Перо лёгкости работает из рук, инвентаря и обеих сумок. Легендарное исключает урон от падения. Конфликтующая сумка остаётся целой у источника. После замечаний по 200df40 проверяем возврат вещей от существ, из оплаты и печи до изъятия. Творческая панель и курсор изменяются совместно. Копирование во внешний сундук разрешено. После приёмки 9f521dd закрыты обход паузы, потеря предмета с курсора и смещаемого рюкзака, повторный выброс, вложение в переносимый сундук и частичный возврат оплаты при нехватке места. После приёмки 2ec389f номер действия исключает повторный выброс после подбора, неизменённые ячейки не затирают добычу. При копировании сервер проверяет блок и место для рюкзака. После приёмки 2835009 подтверждаем и принятые переносы, проверяем очистку с корзиной и исключаем выброс копии из личной ячейки при занятом курсоре. Пустой сундук в рюкзаке не прерывает защиту. Проверены мешки, выбор блока, остаток при выбросе и очистка курсора. Сервер сверяет доступность ячеек при расчёте защиты и переносе. Выбор блока не ограничивает замену ванильного мешка. Сохранённые недоступные вещи учитываются при проверке единственности. Бонус действует из доступной ячейки даже при дополнительном пустом компоненте мешка.

- [08.02](../artifacts/issues/02-wards.md) · Огненный оберег защищает от огня и лавы, оберег лучника — от стрел. Проверены пять редкостей, совместное ношение и раздельные попадание и горение. Проверки сочетаний и обработки попаданий не зависят от чисел первой модели. Сценарий 33 на всех пяти редкостях проверяет чужие источники и союзника отдельно от таблицы.

- [08.03](../artifacts/issues/03-wind.md) · Кольцо ветра ускоряет ходьбу и бег одним множителем. Перенос сохраняет прибавку, снятие возвращает исходную скорость. Значок показывает серверный процент. Во время работы джетпака кольцо и индикатор отключаются. Обычный прыжок сохраняет прибавку. При изменении прибавки атрибут сразу передаётся владельцу. Проверены одиночное включение тяги и четыре включения через тик между штатными обновлениями.

- [08.04](../artifacts/issues/04-series.md) · Кольца горняка и старателя складывают прибавки после чар. Одна проходка даёт один шаг, 100 активных тиков без добычи снимают серию. Сценарий 35 и все пары редкостей проверены. При изменении процента кирка сохраняет выполненную работу. Перед проходкой учитываем чары только что выбранного бура. Смена равнозначной кирки и отложенное завершение предыдущего блока сохраняют накопленную работу. При выборе кирки перед ударом учитываются её чары. Необычный бур с «Эффективностью II» при +110% проходит породу твёрдости 3,5 ровно за 4 тика. В прыжке дробные скорости 4,2 и 2,1 дают 25 и 50 тиков без ошибки округления. Смена кирки после отпускания кнопки учитывается перед отложенным замером. После прерывающей замены возврат к прежней кирке не возобновляет накопление в старом ударе. До конца удара с кольцом чары сверяются и при снятии кольца или смене типа инструмента. Получение и снятие кольца между замерами учитывается и при нулевой серии старателя. Успешный подбор кольца или сумки с ним учитывается до следующего действия. Мир с неподдерживаемым форматом не создаёт данных удара. Возврат вещей наблюдателю учитывается при фактической выдаче, даже при выбросе до следующего тика.

- [08.05](../artifacts/issues/05-talisman.md) · Талисман мастера сохраняет отдельные единицы прочности инструмента после чар. При трёх срабатываниях на девяти блоках расход бура равен шести. В открытой сумке даже во второй руке подсказка прочности обновляется по текущим ячейкам.

- [09.01](../weapons/issues/01-turret.md) · Турель стреляет по ближайшему видимому противнику волны. Пять редкостей, одна стопка стрел, сохранение остатка и срока выстрела. Предварительный урон сверить в 09.05. После проверки 45cfcfc учтены выступающие формы у линии огня и исключена повторная выдача при демонтаже.

- [09.02](../weapons/issues/02-launcher.md) · Камнемёт тратит один булыжник и поражает открытые цели волны в двух блоках от попадания. Тип и боеприпасы каждого орудия сохраняются, урон проверить в 09.05. После проверки b544501 исправлена диагональная граница и исключена выдача редкости другого орудия при несовпадении сохранений. При равной дальности приоритет UUID сохраняется и при перестановке координат. Проверка радиуса учитывает координаты обеих точек на границе сферы.

- [09.03](../weapons/issues/03-projectiles.md) · Стрела и камень летят до первого контакта или предела дальности. Полёт сохраняется при паузе и проломе, завершается с боем. Проверены укрытие и промах для двух участников. После проверки da418f5 учитываются касание угла, замена установки до первого шага и ожидание загрузки сущностей. После 120a0ee сверка установок и возврат противников идут до полёта. Начало шага и радиус проверяются до округления для отрисовки. После 38e125a исправлены касание выходной грани, край дальности вдали от начала мира и укрытие вдоль ребра. Сохранение 17 переносит оба варианта направления из 16. После проверки 6457f25 луч проверки укрытия выходит из точки удара без сдвига, учитывает рёбра и перемещение формы поршнем. Стыки частей сплошной стены защищают от камня, наружный край открыт. Прицел учитывает касание преграды у самого орудия. Ожидание загрузки не сближает попадания по неподвижной цели. Запись 18 сохраняет общий тик работы орудий для полного интервала при переносе и восстановлении. Срок готовности сверяем до отката часов мира.

- [09.04](../weapons/issues/04-pusher.md) · Поршневой отбойник задерживает одного врага без зарядов. Препятствия ограничивают движение, срок защиты от встречных толчков хранится с осадой. Половина дистанции для мини-босса и 60 тиков защиты предварительны. Теперь толчок засчитывается после проверки новой позиции цели. Проверки переноса и равного зазора независимы от предварительного срока защиты.

- [09.05](../weapons/issues/05-benchmark.md) · За 30 секунд легендарная пара в условном примере убивает 18 / 28 зомби, с бронёй и каждым пятым выстрелом мимо 11 / 17. На повороте отбойник отложил первый удар по ядру на 20 тиков. Для дальнейших сравнений сохранены предварительные 6 / 5 урона и защита на 60 тиков. На повороте проверены координаты до и после толчка и данные перемещения обоих защитников.

- [10.01](../economy/issues/01-income.md) · За каждую гибель врага волны в общую казну поступает 2 монеты за очко стоимости в первой модели. После поражения в истории сохраняется сумма до расходов, остаток обнуляется. Формат 20. При переходе с формата 2 оплачивается и гибель до конца пересчёта без повтора при перезагрузке. Пересчёт учитывает снимки выживших до загрузки их чанков и сверяет метки состояния.

- [10.02](../economy/issues/02-purchase.md) · Во время подготовки игрок покупает у ядра целую партию. Команда видит общий остаток, повтор номера запроса не списывает монеты второй раз. При тратах напарника обновляется остаток. Причины отказов остаются в личном чате даже при нескольких быстрых запросах. Потеря доступа к ядру и неверный номер покупки получают отдельные пояснения.

- [10.03](../economy/issues/03-unlock.md) · Самостоятельная добыча и производство открывают команде слитки, редстоун и арбалет на второй странице магазина до полного поражения.

- [10.04](../economy/issues/04-drill-stock.md) · Добытый буром товар открывается при поступлении в общее хранилище. Само изъятие, железное сырьё и разбор старой проводки ассортимент не расширяют.

- [10.05](../economy/issues/05-contention.md) · Покупки и ремонт обрабатываются после урона и смены этапа в порядке получения. Последние 10 оплачивают один результат, а при загрузке игрок получает только недостающие оплаченные партии. При восстановлении учитываем и уже оплаченный слитком ремонт. Повторный ПКМ вслед за закрытием возвращает окно. При чередовании нескольких покупок и ремонтов учитываем порядок выдачи. Сверка прежних расходов при входе защищает новую добычу после паузы. При переходе с ранней записи формата 21 сохраняем её предел зачёта покупок за ремонт.

- [11.01](../wave-rewards/issues/01-vote.md) · Команда выбирает одну из трёх открытых наград. Сервер сохраняет порядок, голоса и итог до отправки игрокам, разыгрывает ничью среди лидеров и выдаёт одно улучшение даже без голосов.

- [11.02](../wave-rewards/issues/02-electorate.md) · При возвращении учитывается последний голос участника. Номер нажатия защищает смену решения от повтора. При выходе и ручном продолжении сервер сразу проверяет, все ли присутствующие с правом голоса уже выбрали награду. При входе и после переноса сервер сверяет весь состав до отправки кнопок, включая второй вход в том же тике. При немедленном итоге также выполняется возврат из шахты. Пересоздание экрана порталом сохраняет номер следующего нажатия.

- [11.03](../wave-rewards/issues/03-health.md) · Два усиления ядра дают максимум 1200 с сохранением ранения. Дополнительные сердца выдаются по составу осады с первого допуска, оба эффекта прекращаются при поражении. На паузе сердца восстанавливаются сразу, при наступившем поражении выживший не лечится, у зрителя без допуска старый бонус снимается. При раздельном сохранении мира и участника повторного лечения нет. Бонусы прекращаются до удаления базы. До первой передачи вещей учитываем потерю по подтверждённой выдаче сердца. Частичное восстановление не повторяет лечение. Вход до установки ядра закрывает устаревшее подтверждение. При двух раздельных сохранениях подряд вторая потеря учитывается до загрузки базы. Учтены прежний возврат за победу и смертельный удар вместо паузы. Формат 24 сверяет отмену допуска в мире и у игрока. Остаток с курсора сохраняется за неучастником. Возврат после закрытия допуска сохраняет предмет зрителя при поражении чужой команды. Завершённый перенос зрителя распознаётся и после загрузки старого исхода.

- [11.04](../wave-rewards/issues/04-walls.md) · Отмеченный камень внутри базы выдерживает 6, 7 и 8 ударов до пролома при нуле, одной и двух наградах. При смене прочности сохраняется нанесённый урон.

- [11.05](../wave-rewards/issues/05-damage.md) · Бонус к урону защитников, отмеченных ловушек и орудий применяется по одному разу на цель волны. Полёт сохраняет урон, оба клиента получают здоровье поражённых орудием целей. При цепном подрыве отметка сохраняется до удаления блока, а UUID поджигателя доступен и после загрузки. Поджог стрелой учитывает выход стрелка, а ранее зажжённая ловушка срабатывает и после его гибели. Облако туманного зелья сохраняет происхождение при выходе метателя и после загрузки. Для старого облака достаточно сохранённого игрой UUID игрока вне уровня. Заряд из раздатчика не получает отметку стоящего рядом динамита.

- [11.06](../wave-rewards/issues/06-discount.md) · Цена ремонта за монеты учитывает только выбранные скидки, округляется вверх с минимумом 1 и совпадает с меню. Поражение снимает скидку, сохраняя открытие.

- [12.01](../permanent-rewards/issues/01-first-boss.md) · Гибель обязательного босса даёт дополнительный выбор даже при поражении до зачистки. Только первая победа мира на каждом таком номере сразу приносит 2 очка по первой модели. Сценарий 19 проверен с загрузкой и повтором событий. Запись убийства орудием следует за полным залпом. В чате видны и нулевые итоги.

- [12.02](../permanent-rewards/issues/02-choice.md) · За каждое поражение весь мир получает 1 очко и голосует за открытие или ещё 2 очка. До 2, 3 или 4 предложений в зависимости от числа побед. Испытаны ничья, отсутствие голосов, повтор и смена состава. При входе с готовым итогом кнопок нет, возрождение сохраняет Esc, отклонённый в режиме зрителя клик не блокирует следующий. Смена режима и завершение переноса сразу обновляют состав голосующих и кнопки, не отменяя Esc. При повторном показе итога режим игрока уже не меняется.

- [12.03](../permanent-rewards/issues/03-consecutive.md) · Каждый побеждённый босс добавляет выбор. Выданные открытия исключаются, оставшиеся очки начисляются сразу, если открытий больше нет. После окончания выдачи возрождение показывает результат без повторного объявления гарантии. При решающем голосе возродившийся также получает сводку об осаде.

- [12.04](../permanent-rewards/issues/04-resume-choice.md) · Последний выход сохраняет остаток времени. Сервер продолжает прежний выбор и разрешает новое ядро после выдачи всех наград.

- [12.05](../permanent-rewards/issues/05-weapons.md) · Три рецепта орудий и их улучшения открываются по видам для всего мира. Орудие, потерянное при поражении, изготавливается заново.

- [12.06](../permanent-rewards/issues/06-equipment.md) · Автоматический бур открывается после турели, семь артефактов после любого первого орудия. Каждый рецепт и все его улучшения доступны команде мира.

- [12.07](../permanent-rewards/issues/07-unlock-discount.md) · Постоянное открытие добавляет скидку в будущие тройки. Цена снижается только при выборе за волну и сбрасывается при новом старте.

- [13.01](../research/issues/01-study.md) · Команда предлагает и изучает технологию по K в любом мире. Нужна поддержка больше половины присутствующих к последнему ответу или за 60 секунд. Установка ядра сохраняет выбор, начало боя отменяет без списания. При смене живого состава досрочный старт также имеет приоритет перед истечением срока. Зритель видит дерево и таймер.

- [13.02](../research/issues/02-branches.md) · Все пять ветвей доступны за 15 очков первой модели. Обе связи между ветвями проверяются при предложении и перед списанием. Изученное сохраняется без выдачи рецептов.

- [13.03](../research/issues/03-range.md) · «Дальний выстрел» даёт турелям +4 блока в первой модели. На 21 блоке стреляет только легендарная. Восстановлен полёт за прежним пределом 20. При загрузке из 13.02 выпущенные стрелы всех редкостей долетают с исходной дальностью.

- [13.04](../research/issues/04-targeting.md) · «Наведение» позволяет сменить приоритет одной турели через ПКМ в приседе с пустыми руками. За пределами видимости босса цель снова ближайшая.

- [13.05](../research/issues/05-hopper.md) · После «Подачи стрел» соседняя воронка пополняет турель без переполнения и сброса времени до выстрела. Ручная загрузка доступна с самого начала. После приёмки исключён перехват выбрасывателя и сбора предметов снизу.

- [13.06](../research/issues/06-fortify.md) · Технологии и награды складываются от одной базы. После поражения новое ядро имеет 1100 здоровья, а отмеченный камень внутри базы — 33 прочности. Форматы 28–29 получают недостающий эффект один раз.

- [13.07](../research/issues/07-field-repair.md) · «Полевой ремонт» после обеих предпосылок повышает эффективность всех четырёх оплат в бою с 50% до 75%. Цена, скидка и восстановление при подготовке сохраняются.

- [13.08](../research/issues/08-supplies.md) · При той же цене «Запасы» дают 5 хлеба, «Снабжение» — 20 стрел. Проверяется место под всю партию. При восстановлении действует оплаченный размер.

- [13.09](../research/issues/09-return.md) · У каждого свой лимит на подготовку. Успешный перенос расходует одну попытку и ведёт к нынешнему ядру, вторая открывается сразу после изучения. Проверен сценарий 21.

### История обсуждений

- [x] [00.01 · Как противники волны штурмуют базу и что остаётся после боя?](issues/01-siege-ai.md)
- [x] [00.02 · Как действуют правила штурма в спорных ситуациях?](issues/02-siege-edge-cases.md) · после 00.01
- [x] [00.03 · Как команда зарабатывает валюту и что может докупить перед боем?](issues/03-economy.md)
- [x] [00.04 · Что игроки сохраняют после проигранной осады?](issues/04-permanent-rewards.md) · после 00.03
- [x] [00.05 · Как команда развивает дерево исследований между осадами?](issues/05-research-tree.md) · после 00.04
- [x] [00.06 · Какие правила применяем после пяти раундов обсуждения?](issues/06-design-decisions.md) · после 00.05
- [x] [00.07 · Что войдёт в первую играбельную версию?](issues/07-first-version.md) · после 00.06
- [x] [00.08 · Какие сумки, буры и другие инструменты из модов могут пригодиться в вылазках Everdeep?](issues/08-mining-research.md) · после 00.06
- [x] [00.09 · Что взять в вылазку помимо шахтёрской кирки?](issues/09-expedition-gear.md) · после 00.07, 00.08
- [x] [00.10 · Какие характеристики меняются с редкостью и как оценивать орудия?](issues/10-drills-and-artifacts.md) · после 00.09
- [x] [00.11 · Как действуют артефакты, как оценивать силу орудий и что обновляется после волны?](issues/11-equipment-and-mining-world.md) · после 00.10

## Fog

- Вопросы перед началом разработки разобраны в [аудите](../start-questions.md). Способ получения блока перехода и джетпака в выживании уточняется в [01.01](../worlds/issues/01-expedition.md) и [07.10](../expedition-gear/issues/10-jetpack.md). Атака и особое появление первого босса проверяются в [05.04](../waves/issues/04-boss.md).
- Расход угля, цены изготовления, урон, темп открытий и пределы нагрузки требуют измерений в [00.13](issues/13-yield.md)–[00.16](issues/16-progress.md), [09.05](../weapons/issues/05-benchmark.md), [00.18](issues/18-load.md) и [00.28](issues/28-dedicated.md). Пределы для движка не выводить из тестов игровой логики.
- Если отключившиеся защитники не вернутся, пауза может длиться бессрочно. Сохранить действующее правило в [03.04](../siege-cycle/issues/04-pause.md) и проверить при совместной игре в [00.28](issues/28-dedicated.md). Идеи за пределами первой версии из [вопроса 33](spec.md#33-идеи-из-исходного-обсуждения) не входят в выпуск.
