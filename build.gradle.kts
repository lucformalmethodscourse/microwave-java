plugins {
    application
}

repositories {
    mavenCentral()
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

dependencies {
    val slf4jVersion = "2.0.17"
    implementation("org.slf4j:slf4j-api:$slf4jVersion")
    runtimeOnly("org.slf4j:slf4j-simple:$slf4jVersion")

    val jlineVersion = "4.7.1"
    implementation("org.jline:jline-terminal:$jlineVersion")
    runtimeOnly("org.jline:jline-terminal-ffm:$jlineVersion")

    implementation("com.github.dakusui:valid8j:2.1.7")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("net.jqwik:jqwik:1.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("microwave.Main")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

tasks.run {
    standardInput = System.`in`
}

tasks.test {
    useJUnitPlatform {
        excludeTags("failing-demo")
    }
}

tasks.register<Test>("demoFailingProperties") {
    group = "verification"
    description = "Run deliberately failing jqwik shrinking demos (expected to fail)."
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("failing-demo")
    }
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}