package app.platform.base.game

import org.godotengine.godot.GodotActivity

/**
 * Экран игры «Пупу»: движок Godot, встроенный в приложение как библиотека (org.godotengine:godot).
 * Работает в отдельном процессе :game (см. AndroidManifest): Godot поддерживает один экземпляр на процесс,
 * а выход из игры завершает процесс игры, не затрагивая платформу.
 * Проект игры лежит в app/src/main/assets (project.godot, main.gd, main.tscn).
 * Подробности и ограничения: docs/GAME.md.
 */
class GameActivity : GodotActivity()
