// The desktop side of app packages: pub-kit, a command-line tool that packs, unpacks and checks a PUB app with the same
// validators and JavaScript engine the phone uses (:core), and the authoring kit that carries it to any AI harness.
plugins { `java-library` }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
// :core exposes its sign-in dependency; the tool never touches sign-in, so the jar leaves it out.
configurations.runtimeClasspath { exclude(group = "com.nimbusds") }
dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
}
tasks.test { workingDir(rootProject.projectDir) }

// One self-contained jar: java -jar pub-kit.jar check my-app
val kitJar = tasks.register<Jar>("kitJar") {
    archiveFileName.set("pub-kit.jar")
    manifest { attributes("Main-Class" to "app.pub.kit.Main") }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(sourceSets.main.get().output)
    // The classpath's jars (core, the engine, the JSON library) are built first, then unpacked into this one.
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } })
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/versions/**", "module-info.class")
}

// The kit people download: the skill folder with the tool inside, ready to unzip into a harness's skills folder.
tasks.register<Zip>("authoringKit") {
    archiveFileName.set("pub-app-authoring.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    into("pub-app-authoring") {
        // Unix line endings whatever the checkout used, so the shell wrapper runs and the guide reads the same everywhere.
        from("pub-app-authoring") {
            exclude("**/*.cmd", "**/*.png")
            filteringCharset = "UTF-8"
            filter(org.apache.tools.ant.filters.FixCrLfFilter::class, "eol" to org.apache.tools.ant.filters.FixCrLfFilter.CrLf.newInstance("lf"))
            filesMatching("tools/pub-kit") { permissions { unix("rwxr-xr-x") } }
        }
        from("pub-app-authoring") { include("**/*.cmd", "**/*.png") }
        from(kitJar) { into("tools") }
        // The kit is shared on its own, so its license and the notices for the libraries in the jar travel with it.
        from(rootProject.file("LICENSE"))
        from(rootProject.file("app/src/main/assets/licenses")) {
            include("THIRD-PARTY-NOTICES.md", "Apache-2.0.txt", "Rhino-*.txt")
            into("licenses")
        }
    }
}
