package io.github.lookoutldz.bilifollower.config

import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryFlag
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermissions

/**
 * Prepares the local data directory and the SQLite file so that only the current user can read them: modes 700 and
 * 600 where the file system has POSIX permissions (macOS, Linux), an owner-only ACL where it has ACLs (Windows).
 */
object DataDirInitializer {

	const val DB_FILE_NAME = "bili-follower.db"

	private val log = LoggerFactory.getLogger(javaClass)

	private val dirPermissions = PosixFilePermissions.fromString("rwx------")
	private val filePermissions = PosixFilePermissions.fromString("rw-------")

	/** Creates the directory and an empty db file if missing, restricts both to the owner, returns the db file path. */
	fun initialize(dataDir: Path): Path {
		Files.createDirectories(dataDir)
		restrictToOwner(dataDir, isDirectory = true)
		val dbFile = dataDir.resolve(DB_FILE_NAME)
		if (Files.notExists(dbFile)) {
			Files.createFile(dbFile)
		}
		restrictToOwner(dbFile, isDirectory = false)
		return dbFile
	}

	private fun restrictToOwner(path: Path, isDirectory: Boolean) {
		val views = path.fileSystem.supportedFileAttributeViews()
		when {
			"posix" in views -> Files.setPosixFilePermissions(path, if (isDirectory) dirPermissions else filePermissions)
			"acl" in views -> setOwnerOnlyAcl(path, isDirectory)
			else -> log.warn("Cannot restrict access to {}: the file system supports neither POSIX permissions nor ACLs", path)
		}
	}

	/** Replaces the ACL with a single full-control entry for the owner; a directory passes it on to new children. */
	private fun setOwnerOnlyAcl(path: Path, isDirectory: Boolean) {
		val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java)
		val entry = AclEntry.newBuilder()
			.setType(AclEntryType.ALLOW)
			.setPrincipal(view.owner)
			.setPermissions(*AclEntryPermission.entries.toTypedArray())
			.apply { if (isDirectory) setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT) }
			.build()
		view.acl = listOf(entry)
	}
}
