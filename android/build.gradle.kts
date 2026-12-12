buildscript {
    repositories { google(); mavenCentral() }
    dependencies {
        // Keep the build JVM's Netty modules aligned on a patched 4.1 release.
        classpath(platform("io.netty:netty-bom:4.1.142.Final"))
        constraints {
            add("classpath", "com.google.guava:guava:33.7.2-jre")
            add("classpath", "org.apache.commons:commons-compress:1.28.0")
            add("classpath", "commons-codec:commons-codec:1.23.0")
            add("classpath", "commons-io:commons-io:2.22.0")
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.7")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
            for (module in listOf("bcpkix-jdk18on", "bcprov-jdk18on", "bcutil-jdk18on")) {
                add("classpath", "org.bouncycastle:$module:1.85")
            }
        }
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.15" apply false
    id("com.google.gms.google-services") version "4.4.2" apply false
}
