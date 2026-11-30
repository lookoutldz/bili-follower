package io.github.lookoutldz.bilifollower.config

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** Prepares the local data directory (mode 700) and the SQLite file (mode 600). */
object DataDirInitializer {

	const val DB_FILE_NAME = "bili-follower.db"

	private val dirPermissions = PosixFilePermissions.fromString("rwx------")
	private val filePermissions = PosixFilePermissions.fromString("rw-------")

	/** Creates the directory and an empty db file if missing, enforces permissions, returns the db file path. */
	fun initialize(dataDir: Path): Path {
		Files.createDirectories(dataDir)
		Files.setPosixFilePermissions(dataDir, dirPermissions)
		val dbFile = dataDir.resolve(DB_FILE_NAME)
		if (Files.notExists(dbFile)) {
			Files.createFile(dbFile)
		}
		Files.setPosixFilePermissions(dbFile, filePermissions)
		return dbFile
	}
}
