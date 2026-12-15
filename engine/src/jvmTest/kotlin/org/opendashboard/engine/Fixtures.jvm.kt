package org.opendashboard.engine

import java.io.File

actual fun readFixture(path: String): ByteArray = File(System.getProperty("od.fixtures"), path).readBytes()
