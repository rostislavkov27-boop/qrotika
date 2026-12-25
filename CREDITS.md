# Авторство и источники идей

Весь код и скин в этом проекте написаны для Living Mind. Код из других проектов не копировался и не подключён.

Открытые проекты, которые смотрели ради общих принципов:
- Baritone (LGPL-3.0), github.com/cabaletta/baritone: важность плавных поворотов.
- mineflayer-pathfinder (MIT), github.com/PrismarineJS/mineflayer-pathfinder: перестраивать путь только при изменениях.
- SmartBrainLib (MPL-2.0), и «мозг» самой игры: отдельно «куда идти» и «куда смотреть».
- Mindcraft, github.com/mindcraft-bots/mindcraft: модели разрешён только ограниченный набор действий.

## 0.4.0
Поиск пути (`brain/PathFinder.java`) написан заново на Java. Идеи взяты из описания mineflayer-pathfinder
(MIT, github.com/PrismarineJS/mineflayer-pathfinder) и Baritone (LGPL-3.0): A* с ценой каждого движения,
копание и установка блоков как часть пути, не вскрывать жидкости, запрещать ломать чужое. Код не копировался.
