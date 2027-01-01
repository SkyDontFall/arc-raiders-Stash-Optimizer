package app.stashopt.core

import kotlinx.serialization.Serializable

/** One game account. Its stash and choices live in their own state file; its API key in the key vault. */
@Serializable
data class Profile(val id: String, val name: String)

@Serializable
data class ProfileList(val profiles: List<Profile> = listOf(Profile(Profiles.MAIN, Profiles.MAIN_NAME)), val active: String = Profiles.MAIN) {
    val activeProfile get() = profiles.firstOrNull { it.id == active } ?: profiles.first()
    /** The switcher only shows once there is more than one. */
    val many get() = profiles.size > 1
}

/** Adding, renaming and removing profiles. Pure, so it can be tested; the app stores the result. */
object Profiles {
    const val MAIN = "main"
    const val MAIN_NAME = "Main"
    const val MAX = 8
    const val MAX_NAME = 24
    private val ID = Regex("^[a-z0-9]{1,12}$")

    fun validId(id: String) = ID.matches(id)

    fun cleanName(raw: String): String = Limits.name(raw).take(MAX_NAME)

    /** The file each profile's state is saved in. "main" keeps the file from before profiles. */
    fun stateFile(id: String): String = if (id == MAIN) "state.json" else "state-$id.json"

    sealed interface Change {
        data class Ok(val list: ProfileList, val id: String) : Change
        data class Bad(val why: String) : Change
    }

    fun add(l: ProfileList, rawName: String): Change {
        val name = cleanName(rawName)
        if (name.isEmpty()) return Change.Bad("Give the account a name, such as Alt.")
        if (l.profiles.size >= MAX) return Change.Bad("You can have up to $MAX accounts.")
        if (l.profiles.any { it.name.equals(name, ignoreCase = true) }) return Change.Bad("There's already an account called $name.")
        var n = l.profiles.size + 1
        while (l.profiles.any { it.id == "p$n" }) n++
        val id = "p$n"
        return Change.Ok(l.copy(profiles = l.profiles + Profile(id, name)), id)
    }

    fun rename(l: ProfileList, id: String, rawName: String): Change {
        val name = cleanName(rawName)
        if (name.isEmpty()) return Change.Bad("Give the account a name.")
        if (l.profiles.none { it.id == id }) return Change.Bad("That account doesn't exist any more.")
        if (l.profiles.any { it.id != id && it.name.equals(name, ignoreCase = true) }) return Change.Bad("There's already an account called $name.")
        return Change.Ok(l.copy(profiles = l.profiles.map { if (it.id == id) it.copy(name = name) else it }), id)
    }

    /** Removes a profile. The last one can't go. Removing the open one opens the first left. */
    fun remove(l: ProfileList, id: String): Change {
        if (l.profiles.none { it.id == id }) return Change.Bad("That account doesn't exist any more.")
        if (l.profiles.size == 1) return Change.Bad("You need at least one account.")
        val left = l.profiles.filter { it.id != id }
        return Change.Ok(ProfileList(left, if (l.active == id) left.first().id else l.active), id)
    }

    fun switch(l: ProfileList, id: String): ProfileList = if (l.profiles.any { it.id == id }) l.copy(active = id) else l

    /**
     * Accounts of [old] whose API key must go when a restore puts [new] in place. Ids are used again, so
     * the same id with another name is another account.
     */
    fun keysToClear(old: ProfileList, new: ProfileList): List<String> =
        old.profiles.filter { o -> new.profiles.none { it.id == o.id && it.name.equals(o.name, ignoreCase = true) } }.map { it.id }

    /** Cleans a stored or restored list: valid ids, names, no repeats, at least Main, active one that exists. */
    fun clean(l: ProfileList?): ProfileList {
        val seen = HashSet<String>()
        val ps = (l?.profiles ?: emptyList()).filter { validId(it.id) && seen.add(it.id) }.take(MAX)
            .map { it.copy(name = cleanName(it.name).ifEmpty { if (it.id == MAIN) MAIN_NAME else "Account" }) }
        val list = ps.ifEmpty { listOf(Profile(MAIN, MAIN_NAME)) }
        val active = l?.active?.takeIf { a -> list.any { it.id == a } } ?: list.first().id
        return ProfileList(list, active)
    }
}
