plugins { java }
java { toolchain { languageVersion.set(JavaLanguageVersion.of(25)) } }
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
dependencies {
    // Set to the Paper API matching your server (check https://papermc.io/downloads / repo for 26.3)
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    // Use the BetterModel version installed on the server (3.7.0 lists 26.3 support)
    compileOnly("io.github.toxicity188:bettermodel-bukkit-api:3.7.0")
}
