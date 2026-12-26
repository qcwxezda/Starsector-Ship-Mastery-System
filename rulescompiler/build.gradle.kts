import org.gradle.api.tasks.JavaExec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.5.0"
}

val modRootDir = rootProject.projectDir.parentFile

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.yaml:snakeyaml:2.7")
}

kotlin {
    jvmToolchain(27)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_27)
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(27))
    }
}

tasks.register<JavaExec>("compileRules") {
    group = "rules"
    description = "Compiles rules.yaml into rules.csv; use -PdebugRules=true for readable generated tokens."
    dependsOn(tasks.named("classes"))
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("rulescompiler.Compiler")
    val rulesYaml = modRootDir.resolve("data/campaign/rules.yaml")
    val rulesCsv = modRootDir.resolve("data/campaign/rules.csv")
    val debugRules = providers.gradleProperty("debugRules").orElse("false")
    args(rulesYaml.absolutePath, rulesCsv.absolutePath, "--debug=${debugRules.get()}")
    inputs.file(rulesYaml)
    inputs.property("debugRules", debugRules)
    outputs.file(rulesCsv)
}

tasks.register<JavaExec>("testRules") {
    group = "verification"
    description = "Runs the rules compiler regression checks."
    dependsOn(tasks.named("compileRules"), tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("rulescompiler.CompilerTest")
    workingDir = modRootDir
}

tasks.named("check") {
    dependsOn(tasks.named("testRules"))
}

tasks.named("test") {
    enabled = false
}