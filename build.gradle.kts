plugins {
    id("java")
    application
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.ow2.asm:asm:9.9")
    implementation("org.ow2.asm:asm-tree:9.9")
    implementation("org.ow2.asm:asm-analysis:9.9")
    implementation("org.ow2.asm:asm-util:9.9")
    implementation("com.google.code.gson:gson:2.11.0")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)
application.mainClass = "org.example.Main"

tasks.processResources {
    exclude("*.jar")
}

val agentJar = tasks.register<Jar>("agentJar") {
    archiveFileName = "coverage-agent.jar"
    manifest.attributes["Premain-Class"] = "org.example.CoverageAgent"
    from(sourceSets.main.get().output) { include("org/example/CoverageAgent*.class") }
    val asm = configurations.runtimeClasspath.get().filter {
        it.name.startsWith("asm-9.") || it.name.startsWith("asm-tree-9.")
    }
    from(asm.map { zipTree(it) }) {
        include("org/objectweb/asm/**")
    }
}

tasks.test {
    useJUnitPlatform()
    dependsOn(agentJar)
    systemProperty("agent.jar", agentJar.get().archiveFile.get().asFile.absolutePath)
}
