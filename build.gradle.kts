plugins {
    java
    `maven-publish`
    // 在根项目声明 apply false，统一 classloader 解决兄弟模块 BuildService 冲突
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21" apply false
}

allprojects {
    group = property("group") as String
    version = property("version") as String

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.arcartx.com/repository/maven-releases/")
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "maven-publish")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
    }

    // 共享的 NMS 逻辑必须分别经过每个版本的 Paperweight 映射。
    if (path.startsWith(":nms:")) {
        val module = name
        val craft = when (module) {
            "v1_18_2" -> "v1_18_R2"
            "v1_19" -> "v1_19_R1"
            "v1_19_3" -> "v1_19_R2"
            "v1_19_4" -> "v1_19_R3"
            "v1_20_1" -> "v1_20_R1"
            "v1_20_2" -> "v1_20_R2"
            "v1_20_4" -> "v1_20_R3"
            else -> null
        }
        val params = mapOf(
            "module" to module,
            "craft" to ("org.bukkit.craftbukkit" + (craft?.let { ".$it" } ?: "")),
            "boxReach" to (module !in setOf("v1_18_2", "v1_19", "v1_19_3")),
            "growingMargin" to (module in setOf("v1_21_8", "v1_21_11") || module.startsWith("v26_"))
        )
        val generateCombatBounds = tasks.register<Sync>("generateCombatBounds") {
            inputs.properties(params)
            from(rootProject.file("nms/shared/CombatBounds.java.template")) {
                rename { "CombatBounds.java" }
                expand(params)
            }
            into(layout.buildDirectory.dir("generated/sources/combatBounds/java/main"))
        }
        sourceSets.main { java.srcDir(generateCombatBounds) }

        val commandParams = mapOf(
            "module" to module,
            "craft" to params.getValue("craft"),
            "legacyCommand" to (module == "v1_18_2"),
            "brigadierPlugins" to (craft == null),
            "permissionSet" to (module == "v1_21_11" || module.startsWith("v26_"))
        )
        val generateFakeOp = tasks.register<Sync>("generateFakeOp") {
            inputs.properties(commandParams)
            from(rootProject.file("nms/shared/FakeOpExecutorImpl.java.template")) {
                rename { "FakeOpExecutorImpl.java" }
                expand(commandParams)
            }
            into(layout.buildDirectory.dir("generated/sources/fakeOp/java/main"))
        }
        sourceSets.main { java.srcDir(generateFakeOp) }
    }
}

// API 和 Core 模块编译目标 Java 17（保证低版本服务端兼容）
// NMS 模块由 paperweight 自行管理编译目标
// Example 模块使用 Java 21（依赖 1.21.4 paper-api）
listOf("asteroid-api", "asteroid-core", "asteroid-nms").forEach { name ->
    project(":$name") {
        tasks.withType<JavaCompile> {
            options.release.set(17)
        }
    }
}

tasks.register("deploy") {
    group = "asteroid"
    description = "Publish asteroid-api, asteroid-core and asteroid-nms to Maven repository"
    dependsOn(":asteroid-api:publish", ":asteroid-core:publish", ":asteroid-nms:publish")
}
