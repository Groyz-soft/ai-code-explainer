import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType

plugins {
    id("java")
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "com.ignat"
version = "1.1.1"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

// Путь к локальной IDE можно переопределить в gradle.properties (idePath=...)
val idePath = providers.gradleProperty("idePath")
    .orElse("C:/Program Files/JetBrains/PyCharm Community Edition 2025.2.6.1")
    .get()

dependencies {
    intellijPlatform {
        // Собираем против уже установленной IDE, не скачивая её.
        local(idePath)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

intellijPlatform {
    instrumentCode.set(false)
    buildSearchableOptions.set(false)

    pluginConfiguration {
        id = "com.ignat.aicodeexplainer"
        name = "AI Code Explainer"
        version = "1.1.1"

        description = """
            <p>Объяснение кода с помощью ИИ через любой OpenAI-совместимый API.</p>
            <ul>
                <li>Выделите код и нажмите правой кнопкой → <b>AI Code Explainer → Объяснить код</b> (или Ctrl+Alt+E).</li>
                <li>Можно задавать свои вопросы по коду прямо в панели справа.</li>
                <li>Ответ приходит потоком (стриминг), модель и API-ключ настраиваются в
                    <b>Settings → Tools → AI Code Explainer</b>.</li>
            </ul>
        """.trimIndent()

        vendor {
            name = "Ignat"
        }

        ideaVersion {
            sinceBuild = "252"
            untilBuild = "252.*"
        }
    }
}
