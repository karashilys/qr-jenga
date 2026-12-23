plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.2.0"
}

group = "io.github.karashilys"
// リリース時はタグから版を渡す(-PreleaseVersion=0.1.0)。普段の開発ビルドはSNAPSHOT。
version = providers.gradleProperty("releaseVersion").getOrElse("0.1.0-SNAPSHOT")

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

val zxing = "com.google.zxing:core:3.6.0"

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.1.2.build.+")
    // 実行時は plugin.yml の libraries: でMaven Centralから取得する
    compileOnly(zxing)

    testImplementation(zxing)
    // messages.yml の検証(MiniMessage、YamlConfiguration)に使う
    testImplementation("io.papermc.paper:paper-api:26.1.2.build.+")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    runServer {
        minecraftVersion("26.1.2")
    }
    val props = mapOf("version" to project.version, "zxing" to zxing)
    processResources {
        inputs.properties(props)
        filesMatching("plugin.yml") { expand(props) }
    }
    test {
        useJUnitPlatform()
    }
}
