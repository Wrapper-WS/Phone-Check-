package com.example.model

import kotlin.random.Random

enum class ShareCardStyle {
    DARK,
    TEAL,
}

data class ShareCardCopy(
    val headline: String,
    val supportingLine: String,
) {
    val storageKey: String
        get() = "$headline | $supportingLine"
}

object ShareCardCopyPool {

    private val BAND_85_TO_100_RAW = listOf(
        "My phone is still the boss. | Fast, fresh and not tired at all.",
        "My phone is in perfect form. | It has not given me one problem.",
        "This phone is eating good. | Smooth, quick and fully in charge.",
        "Nobody does it like my phone. | Fast from the first tap to the last.",
        "My phone is in its prime. | Running like the day I bought it.",
        "Zero stress from this phone. | It opens everything before I finish tapping.",
        "My phone woke up and chose excellence. | Every app opens at once.",
        "My phone is looking brand new. | Whatever you are doing to yours, I am doing better.",
        "Tell my phone it is a star. | It deserves every compliment today.",
        "My phone is still fresh. | Not a single lag. Not even one.",
        "I take care of my phone. | And it shows in every number.",
        "My phone passed with distinction. | The teacher has nothing to say.",
        "My phone is ready for another year. | Maybe even two.",
        "My phone is better than yours. | The score does not lie.",
        "This phone is not for sale. | It is too good to let go.",
        "My phone is working overtime for me. | And it is not even sweating.",
        "Smooth like butter. | That is the only way to describe my phone.",
        "My phone just collected its trophy. | Healthy, fast and still going strong.",
        "Old phone, strong performance. | Nobody told it to slow down.",
        "My phone is a first class student. | Top of the class again.",
    )

    private val BAND_70_TO_84_RAW = listOf(
        "My phone is still holding body. | A little tired but still showing up for me.",
        "My phone is doing fine, thank you. | No wahala for now.",
        "My phone is okay, no shaking. | A few scars, but it is standing.",
        "My phone has started to complain small small. | But it still delivers.",
        "My phone is aging gracefully. | Better than most of us, honestly.",
        "Still good, but I can see the signs. | The small delays are starting to show.",
        "My phone is not new, but it is not finished. | There is still work in it.",
        "My phone is a strong middle-aged worker. | Tired on Mondays, fine the rest of the week.",
        "My phone is doing its best. | And its best is still decent.",
        "My phone is in its second chapter. | Still good reading.",
        "My phone is not dead, just a little slow. | Please be patient with it.",
        "This phone has been through a lot. | And it still turns up every morning.",
        "My phone is mostly fine. | The small small problems are just drama.",
        "My phone is mature now. | Slower to move but still reliable.",
        "My phone still has good days. | Just do not open too many apps at once.",
        "My phone deserves a small thank you. | It has earned it.",
        "My phone is fine, but gentle hands only. | Nobody should push it.",
        "My phone is standing on one leg. | But it is standing.",
        "My phone says it can manage. | I choose to believe it.",
        "We are still together, me and my phone. | For now.",
    )

    private val BAND_50_TO_69_RAW = listOf(
        "My phone has suffered enough. | A heavy user carrying a tired phone. Time to retire it with respect.",
        "This phone has seen things. | It has carried me this far. It deserves a rest.",
        "My phone is tired and it is showing. | Every app takes its sweet time.",
        "My phone is begging for a break. | It sighs every time I open the camera.",
        "My phone is moving like Lagos traffic. | You can only wait and pray.",
        "My phone is on its last strength. | A new one is coming. Quietly.",
        "My phone is panting. | It just opened one app.",
        "My phone needs a long leave. | Starting from today.",
        "My phone is working overtime without pay. | Someone should talk to management. That is me.",
        "My phone has aged. | Like all of us at the end of the year.",
        "I think my phone is planning to leave me. | And honestly, I cannot blame it.",
        "My phone is tired of my nonsense. | Too many apps, too little rest.",
        "This phone has done more than its salary. | It is time to appreciate it.",
        "My phone is holding on by prayer. | Please add yours.",
        "My phone takes a nap before every app opens. | Then it wakes up and acts normal.",
        "My phone is carrying burdens. | Heavy apps, old age and my many photos.",
        "My phone is giving me signs. | I am pretending not to see them.",
        "My phone is still working, but only just. | Let us not push it today.",
        "Time to start saving. | My phone just gave me a hint.",
        "My phone is not what it used to be. | Neither is my patience.",
    )

    private val BAND_30_TO_49_RAW = listOf(
        "My phone is begging for retirement. | It is struggling every single day.",
        "My phone is tired of me. | It is doing its best but it is not enough.",
        "My phone freezes at the worst moments. | Always when I am in a hurry.",
        "My phone is dragging itself around. | Every tap is a long journey.",
        "My phone is giving up. | And so is my patience.",
        "Please, someone buy me a new phone. | This one has done enough.",
        "My phone is begging for mercy. | It should have retired two years ago.",
        "My phone takes forever to wake up. | I could cook rice in between.",
        "My phone is crying in the corner. | Too many apps, too little space.",
        "My phone and I need to talk. | It is not you, it is the age.",
        "This phone is a hero. | It just needs to stop now.",
        "My phone looks like a student who did not read. | Lots of blank moments.",
        "My phone is in pain. | Every update makes it worse.",
        "My phone works only when it feels like it. | Mood swings, every day.",
        "My phone has entered survival mode. | One app at a time, please.",
        "My phone is working on borrowed time. | And the loan is almost due.",
        "My phone has given me a final warning. | It is time to listen.",
        "My phone is not slow, it is thinking deeply. | Very deeply. For a very long time.",
        "My phone is begging me to let go. | I am still negotiating.",
        "This phone needs a pension. | It has served well.",
    )

    private val BAND_0_TO_29_RAW = listOf(
        "My phone is on life support. | Please pray for it. Or send me a new one.",
        "This phone has finished its work. | A moment of silence, please.",
        "My phone is almost gone. | Tell my contacts I tried.",
        "My phone is a museum piece. | People pay to see things this old.",
        "Rest in peace, my dear phone. | Not yet gone but very close.",
        "My phone is using its last breath. | Do not open another app.",
        "My phone is about to meet its ancestors. | Almost there.",
        "My phone has retired itself. | It just forgot to tell the screen.",
        "My phone is a full time prayer point. | Please join me.",
        "This phone is not slow, it is gone. | Only the body is still here.",
        "My phone is begging for burial. | Dignified, with a proper ceremony.",
        "Any help for my poor phone? | It needs a new life, not a repair.",
        "My phone has seen the end. | And it is not afraid.",
        "My phone survived everything except time. | Time won.",
        "My phone is ready for the next world. | Please do not wait.",
        "My phone is held together by hope. | And probably a pouch.",
        "I am not using a phone. | I am using a relic.",
        "My phone just asked me for a pension. | I could not say no.",
        "Do not call me. | My phone cannot take it.",
        "My phone has done more than enough. | Let it go.",
    )

    private val byBand: Map<ScoreBand, List<ShareCardCopy>> = mapOf(
        ScoreBand.IN_GREAT_SHAPE to parseLines(BAND_85_TO_100_RAW),
        ScoreBand.STILL_GOOD to parseLines(BAND_70_TO_84_RAW),
        ScoreBand.GETTING_TIRED to parseLines(BAND_50_TO_69_RAW),
        ScoreBand.STRUGGLING to parseLines(BAND_30_TO_49_RAW),
        ScoreBand.FINISHED to parseLines(BAND_0_TO_29_RAW),
    )

    private fun parseLines(rawLines: List<String>): List<ShareCardCopy> {
        return rawLines.map { line ->
            val parts = line.split(" | ", limit = 2)
            ShareCardCopy(
                headline = parts[0].trim(),
                supportingLine = parts.getOrElse(1) { "" }.trim(),
            )
        }
    }

    fun optionsFor(band: ScoreBand): List<ShareCardCopy> = byBand[band].orEmpty()

    fun pickRandomFor(
        band: ScoreBand,
        recentKeys: Collection<String> = emptyList(),
        currentCopy: ShareCardCopy? = null,
        random: Random = Random.Default,
    ): ShareCardCopy {
        val allOptions = optionsFor(band)
        if (allOptions.isEmpty()) {
            return ShareCardCopy(
                headline = "Here is my phone check score.",
                supportingLine = "Checked right on my phone.",
            )
        }

        val excluded = recentKeys.toMutableSet()
        if (currentCopy != null) {
            excluded.add(currentCopy.storageKey)
        }

        val candidates = allOptions.filterNot { it.storageKey in excluded }
            .ifEmpty {
                allOptions.filterNot { currentCopy != null && it.storageKey == currentCopy.storageKey }
            }
            .ifEmpty { allOptions }

        return candidates[random.nextInt(candidates.size)]
    }
}
