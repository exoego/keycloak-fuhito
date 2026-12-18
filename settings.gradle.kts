rootProject.name = "keycloak-fuhito"

// The CodSpeed fork of JMH reports the results of the benchmarks to CodSpeed. It is not on Maven Central, so it
// is built from the submodule. Only the benchmarks need it, so a checkout without the submodule builds the rest.
if (file("third-party/codspeed-jvm/jmh-fork/settings.gradle.kts").exists()) {
    includeBuild("third-party/codspeed-jvm/jmh-fork") {
        dependencySubstitution {
            substitute(module("org.openjdk.jmh:jmh-core")).using(project(":jmh-core"))
            substitute(module("org.openjdk.jmh:jmh-generator-annprocess")).using(project(":jmh-generator-annprocess"))
            substitute(module("org.openjdk.jmh:jmh-generator-bytecode")).using(project(":jmh-generator-bytecode"))
            substitute(module("org.openjdk.jmh:jmh-generator-reflection")).using(project(":jmh-generator-reflection"))
            substitute(module("org.openjdk.jmh:jmh-generator-asm")).using(project(":jmh-generator-asm"))
        }
    }
}
