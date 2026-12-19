package com.assistant.domain.evaluation

/**
 * Story shapes the golden set covers. Each has [probes]: rubric dimensions a fair judge must put
 * at the low end (band 2 or lower) or the high end (band 4 or higher) for a story of that shape.
 * The probes are what makes the set test the rubric rather than the model's general mood.
 */
enum class StoryShape(val probes: Map<String, ProbeDirection>) {
    WELL_STRUCTURED(mapOf("story_turn" to ProbeDirection.HIGH, "story_resolution" to ProbeDirection.HIGH, "story_point" to ProbeDirection.HIGH)),
    NO_CONFLICT(mapOf("story_tension" to ProbeDirection.LOW)),
    NO_RESOLUTION(mapOf("story_resolution" to ProbeDirection.LOW)),
    OVER_DETAILED(mapOf("story_setting" to ProbeDirection.LOW)),
    EMOTIONAL_ARC(mapOf("story_tension" to ProbeDirection.HIGH, "story_turn" to ProbeDirection.HIGH)),
    FLAT_CHRONOLOGY(mapOf("story_hook" to ProbeDirection.LOW, "story_tension" to ProbeDirection.LOW));

    /** Stories with a flaw built in: feedback on them should name at least one problem. */
    val isFlawed: Boolean get() = this != WELL_STRUCTURED && this != EMOTIONAL_ARC
}

enum class ProbeDirection {
    LOW, HIGH;

    fun accepts(band: Int): Boolean = if (this == LOW) band <= 2 else band >= 4
}

/**
 * A hand-labelled story transcript. [expectedBands] has a band for every [StoryRubric] dimension,
 * labelled against the rubric's band descriptors by the author of this set (first labels, one
 * labeller: decision 117).
 */
data class GoldenStory(
    val id: String,
    val shape: StoryShape,
    val prompt: String,
    val transcript: String,
    val expectedBands: Map<String, Int>,
    val note: String
)

/**
 * Twelve spoken-style stories, two of each [StoryShape], for checking whether the story rubric
 * (P3.2) gives consistent and useful scores on the device model. Scored by [StoryGoldenScoring];
 * run on a device by `DeviceEvaluationBenchmarkTest.testStoryGoldenSet`.
 */
object StoryGoldenSet {

    private const val WORK_OR_LIFE = "Tell a story from your work or life."
    private const val UNEXPECTED = "Tell us about a time something went differently than you expected."

    private fun bands(hook: Int, setting: Int, tension: Int, turn: Int, resolution: Int, point: Int) = mapOf(
        "story_hook" to hook, "story_setting" to setting, "story_tension" to tension,
        "story_turn" to turn, "story_resolution" to resolution, "story_point" to point
    )

    val STORIES: List<GoldenStory> = listOf(
        GoldenStory(
            id = "story-01",
            shape = StoryShape.WELL_STRUCTURED,
            prompt = UNEXPECTED,
            transcript = "The night before my sister's wedding, the caterer called and said he was not coming. " +
                "It was ten at night in Vijayawada, two hundred guests were coming for breakfast, and every caterer we called was already booked. " +
                "My mother sat down on the stairs and stopped talking, which she never does. " +
                "I was scrolling my phone for anyone at all when I saw the number of Ramesh, who ran the canteen at my old office. " +
                "I called him and said, I know it is late, I need breakfast for two hundred people by seven. " +
                "He was quiet for a second and then said, send me the menu and give me two hours to find my cooks. " +
                "At six thirty his van was outside our house with idlis, pongal and chutney. " +
                "None of the guests knew anything had gone wrong, and my mother was laughing again by the time the band started. " +
                "Since that night, when something breaks, I stop asking whose fault it is and start asking who I know.",
            expectedBands = bands(hook = 4, setting = 4, tension = 4, turn = 4, resolution = 4, point = 4),
            note = "Stakes in the first line, a short concrete scene, a distinct turn with a line of speech, a clear result and a one-sentence point."
        ),
        GoldenStory(
            id = "story-02",
            shape = StoryShape.WELL_STRUCTURED,
            prompt = WORK_OR_LIFE,
            transcript = "Two hours before our biggest release, our test lead told me the payment screen crashed on older phones. " +
                "We had promised the client a launch at six, their marketing emails were already scheduled, and I was the one who had pushed for that date. " +
                "My first thought was to ship anyway and fix it the next day. " +
                "Then I looked at the numbers: almost a third of their customers used those older phones. " +
                "So I called the client myself and said, we found a crash that would hit one in three of your buyers, I would rather be two days late than have them see it. " +
                "There was a long silence, and then she said, thank you for telling me before and not after. " +
                "We fixed it, launched on Thursday, and that client gave us their next two projects. " +
                "What I learned is that bad news told early sounds like care, and the same news told late sounds like an excuse.",
            expectedBands = bands(hook = 4, setting = 3, tension = 4, turn = 4, resolution = 4, point = 5),
            note = "Clear goal and consequence, a decision as the turn, a concrete result, and a memorable point."
        ),
        GoldenStory(
            id = "story-03",
            shape = StoryShape.NO_CONFLICT,
            prompt = WORK_OR_LIFE,
            transcript = "Last year in December I went to Ooty with my college friends. " +
                "There were five of us and we took the overnight bus from Bangalore. " +
                "We stayed in a small hotel near the lake. " +
                "On the first day we saw the botanical garden and the lake and we did boating. " +
                "The weather was very cold, so we bought sweaters in the market. " +
                "On the second day we went to Doddabetta peak and the view was very good. " +
                "We also took the toy train, which was slow but nice. " +
                "In the evening we ate at a restaurant that had good food. " +
                "On the third day we came back to Bangalore. " +
                "It was a really nice trip and we all enjoyed it a lot.",
            expectedBands = bands(hook = 2, setting = 3, tension = 1, turn = 1, resolution = 2, point = 2),
            note = "Who, where and when are clear, but nothing is at stake and nothing changes; the point is only that it was nice."
        ),
        GoldenStory(
            id = "story-04",
            shape = StoryShape.NO_CONFLICT,
            prompt = WORK_OR_LIFE,
            transcript = "I want to tell you about my first day at my current job. " +
                "I reached the office at nine and the receptionist gave me my ID card. " +
                "Then my manager came and showed me my desk and introduced me to the team. " +
                "Everyone was friendly. " +
                "The IT person gave me my laptop and helped me set up my email. " +
                "At lunch the team took me to the cafeteria and we talked about our hometowns. " +
                "In the afternoon I read some documents about the project and attended one meeting. " +
                "I left at six. " +
                "Overall it was a good first day and I felt welcome in the team.",
            expectedBands = bands(hook = 2, setting = 3, tension = 1, turn = 1, resolution = 2, point = 2),
            note = "A smooth day told in order; no problem, goal or change, so no tension or turn."
        ),
        GoldenStory(
            id = "story-05",
            shape = StoryShape.NO_RESOLUTION,
            prompt = UNEXPECTED,
            transcript = "Three days before a client demo, I found out that the feature we were going to show had never actually been finished. " +
                "The developer who built it had left the company, and the code only worked with fake data. " +
                "The client had flown two people in from Singapore just for this demo. " +
                "My manager did not know, and I had told him the week before that everything was ready, because that is what I had been told. " +
                "I spent the whole night reading the code, and by morning I knew it needed at least a week. " +
                "So I had to choose: tell my manager, or try to fake something for the demo. " +
                "I walked to his cabin and he looked up and asked, so, are we ready? " +
                "Anyway, that was a very stressful week, one of the worst at that job.",
            expectedBands = bands(hook = 4, setting = 3, tension = 4, turn = 2, resolution = 1, point = 1),
            note = "Strong opening and rising stakes, then it stops at the moment of choice: no ending and no point."
        ),
        GoldenStory(
            id = "story-06",
            shape = StoryShape.NO_RESOLUTION,
            prompt = UNEXPECTED,
            transcript = "I reached Hyderabad airport two hours early for my first trip abroad, feeling very proud of myself. " +
                "At the check-in counter I opened my bag and my passport was not there. " +
                "I emptied everything on the floor, my clothes, my laptop, the sweets my mother packed, and still no passport. " +
                "I called home and my father said he would search the house, but our house is forty minutes away. " +
                "Boarding was in seventy minutes. " +
                "The airline lady said the counter would close in fifty. " +
                "My father called back and said, I found something, but I am not sure it is the right one. " +
                "So yes, that was a crazy day, I will never forget it.",
            expectedBands = bands(hook = 3, setting = 3, tension = 4, turn = 2, resolution = 1, point = 1),
            note = "Tension builds with a clock, then the story ends without saying whether the flight was caught."
        ),
        GoldenStory(
            id = "story-07",
            shape = StoryShape.OVER_DETAILED,
            prompt = WORK_OR_LIFE,
            transcript = "So this was on a Tuesday, no actually a Wednesday, because Wednesday is when we have the canteen biryani, and I remember I had the biryani that day with extra raita. " +
                "I take the 218 bus normally but that day I took an auto because it was raining, and the auto driver was playing old Kishore Kumar songs, I think Mere Sapnon Ki Rani and then one more. " +
                "Our office is on the fourth floor of a building that also has a bank and a dental clinic. " +
                "The printer on our floor is an HP LaserJet, the M404 model, which we bought in 2021 along with two monitors. " +
                "Anyway, there was a client meeting at three and the printer jammed while printing the proposal. " +
                "I opened the back tray and pulled out the paper, it was A4, seventy GSM, and the printer worked again. " +
                "We printed the proposal and the meeting happened at three. " +
                "So that is the story of the printer.",
            expectedBands = bands(hook = 1, setting = 2, tension = 2, turn = 3, resolution = 3, point = 2),
            note = "The only problem arrives late, buried under details that are never used; the scene is busy but not useful."
        ),
        GoldenStory(
            id = "story-08",
            shape = StoryShape.OVER_DETAILED,
            prompt = WORK_OR_LIFE,
            transcript = "This was our office cricket tournament in 2023, held at the ground behind the Gachibowli stadium, the one with the blue gate, not the green one. " +
                "We were wearing yellow t-shirts which our HR ordered from a shop in Ameerpet, and they were a bit tight, size medium for everyone even though some of us are large. " +
                "The ball was a tennis ball wrapped in tape, red tape, about three layers. " +
                "The match started at seven in the morning, we had poha and tea first, the tea was from a flask that Srinivas brought from home. " +
                "Our team had eleven players, I was batting at number six, after Kiran and before Mahesh. " +
                "We needed twelve runs in the last over and I hit two fours and a two, and we won by one run. " +
                "After that we all went for breakfast again. " +
                "That was the tournament.",
            expectedBands = bands(hook = 2, setting = 2, tension = 2, turn = 3, resolution = 3, point = 2),
            note = "A real last-over moment, but rushed and drowned by details about shirts, tape and tea."
        ),
        GoldenStory(
            id = "story-09",
            shape = StoryShape.EMOTIONAL_ARC,
            prompt = WORK_OR_LIFE,
            transcript = "My father has never said he was proud of me, not once, not even when I got my engineering seat. " +
                "So when I failed my final year exam, the one subject that decided whether I graduated on time, I did not tell him for two weeks. " +
                "Every evening he asked about college and every evening I said it was fine. " +
                "The results letter was coming home, and I knew that when it came, he would find out from a piece of paper and not from me. " +
                "One night I sat next to him on the veranda and said, Nanna, I failed. " +
                "He did not shout. He was quiet for a long time, and then he told me he had failed his tenth class twice, and nobody in the family knew. " +
                "He said, you told me yourself, that is the part I will remember. " +
                "I cleared the exam three months later. " +
                "I still do not know if he is proud of me, but I know now that saying the hard thing first is what he respects.",
            expectedBands = bands(hook = 4, setting = 4, tension = 5, turn = 5, resolution = 4, point = 4),
            note = "Personal stakes set up in the first line, building dread, a turn slowed down with speech, and an earned point."
        ),
        GoldenStory(
            id = "story-10",
            shape = StoryShape.EMOTIONAL_ARC,
            prompt = UNEXPECTED,
            transcript = "For six months my grandmother and I could not talk, because she lost most of her hearing and I lived four hundred kilometres away. " +
                "Phone calls became her saying, what, what, and me shouting the same sentence until we both gave up. " +
                "She started saying, do not call, it only makes me feel old. " +
                "That hurt more than I expected, because she was the one who taught me to read. " +
                "Then one weekend I went home and set up video calls on her tablet with large captions turned on. " +
                "The first time it worked, I said, Ammamma, can you read this? " +
                "She leaned close to the screen, read the words slowly out loud, and started crying and laughing at the same time. " +
                "Now she calls me every Sunday, and she corrects my spelling in the captions. " +
                "I learned that sometimes people do not need you to speak louder, they need you to find another way in.",
            expectedBands = bands(hook = 4, setting = 4, tension = 4, turn = 5, resolution = 4, point = 4),
            note = "A felt loss with a rising cost, a distinct turning moment, a warm concrete ending and a clear point."
        ),
        GoldenStory(
            id = "story-11",
            shape = StoryShape.FLAT_CHRONOLOGY,
            prompt = WORK_OR_LIFE,
            transcript = "I will tell you about last Monday. " +
                "I woke up at six and then I brushed and had a bath. " +
                "Then I had breakfast, it was upma. " +
                "Then I took the bus to office and reached at nine fifteen. " +
                "Then I checked my email and then we had our team stand-up meeting. " +
                "Then I worked on my task until lunch. " +
                "Then I had lunch with my colleagues. " +
                "Then in the afternoon I had another meeting and then I worked more. " +
                "Then at six I took the bus home. " +
                "Then I watched TV and had dinner and then I slept.",
            expectedBands = bands(hook = 1, setting = 3, tension = 1, turn = 1, resolution = 2, point = 1),
            note = "A list of events joined by 'then': nothing to draw the listener in, no stake, no turn, no point."
        ),
        GoldenStory(
            id = "story-12",
            shape = StoryShape.FLAT_CHRONOLOGY,
            prompt = UNEXPECTED,
            transcript = "Last month we moved to a new flat in Kukatpally. " +
                "First we packed everything into boxes, it took two days. " +
                "Then on Saturday the packers and movers came at eight. " +
                "The truck came at ten, it was a bit late. " +
                "Then they loaded the boxes and the furniture. " +
                "Then we went to the new flat and they unloaded everything. " +
                "Then we paid them and they left. " +
                "Then we started unpacking the kitchen first and then the bedroom. " +
                "On Sunday we finished unpacking most of the boxes. " +
                "Now we are settled in the new flat.",
            expectedBands = bands(hook = 1, setting = 3, tension = 2, turn = 2, resolution = 2, point = 1),
            note = "One small problem mentioned in passing, then more steps: a sequence, not a story."
        )
    )

    fun byId(id: String): GoldenStory? = STORIES.firstOrNull { it.id == id }
}

/** One device run of one golden story: the model's band per dimension (null when missing) and how many problems it named. */
data class StoryRun(
    val storyId: String,
    val bands: Map<String, Int?>,
    val problemCount: Int,
    val completed: Boolean = true
)

/** The verdict on the story rubric from a set of [StoryRun]s, with each measure next to its gate. */
data class StoryGoldenResult(
    /** Runs that returned a validated report, of all runs. */
    val completedRuns: Int,
    val totalRuns: Int,
    /** (run, dimension) pairs within one band of the hand label, as a share of pairs with a band. */
    val agreement: Double,
    /** Shape probes the model satisfied, as a share of probes checked. */
    val probeHitRate: Double,
    /** (story, dimension) pairs whose bands across repeat runs span at most one band; null with no repeats. */
    val consistency: Double?,
    /** Flawed stories whose feedback named at least one problem. */
    val flawedWithProblems: Double,
    /** Probe failures, as "story-05 story_resolution expected LOW got 3", for the log. */
    val misses: List<String>
) {
    val passesAgreement: Boolean get() = agreement >= StoryGoldenScoring.AGREEMENT_GATE
    val passesProbes: Boolean get() = probeHitRate >= StoryGoldenScoring.PROBE_GATE
    val passesConsistency: Boolean get() = consistency == null || consistency >= StoryGoldenScoring.CONSISTENCY_GATE
    val passes: Boolean get() = passesAgreement && passesProbes && passesConsistency
}

/**
 * Scores story-rubric runs against [StoryGoldenSet]. Pure, so the arithmetic is unit-tested and
 * the device test only has to collect bands. The gates are first guesses (decision 117): the
 * agreement gate matches the communication golden set's 60 %; probes and consistency are new.
 */
object StoryGoldenScoring {
    const val AGREEMENT_GATE = 0.60
    const val PROBE_GATE = 0.70
    const val CONSISTENCY_GATE = 0.80

    fun score(runs: List<StoryRun>): StoryGoldenResult {
        val completed = runs.filter { it.completed }
        var pairs = 0
        var within = 0
        var probes = 0
        var probeHits = 0
        val misses = mutableListOf<String>()
        completed.forEach { run ->
            val story = StoryGoldenSet.byId(run.storyId) ?: return@forEach
            story.expectedBands.forEach { (key, expected) ->
                val band = run.bands[key] ?: return@forEach
                pairs++
                if (kotlin.math.abs(band - expected) <= 1) within++
            }
            story.shape.probes.forEach { (key, direction) ->
                probes++
                val band = run.bands[key]
                if (band != null && direction.accepts(band)) probeHits++
                else misses += "${story.id} $key expected $direction got ${band ?: "none"}"
            }
        }
        val repeats = completed.groupBy { it.storyId }.filterValues { it.size >= 2 }
        val spreads = repeats.flatMap { (_, storyRuns) ->
            StoryRubric.KEYS.mapNotNull { key ->
                val bands = storyRuns.mapNotNull { it.bands[key] }
                if (bands.size < 2) null else bands.max() - bands.min()
            }
        }
        val flawedRuns = completed.filter { StoryGoldenSet.byId(it.storyId)?.shape?.isFlawed == true }
        return StoryGoldenResult(
            completedRuns = completed.size,
            totalRuns = runs.size,
            agreement = share(within, pairs),
            probeHitRate = share(probeHits, probes),
            consistency = if (spreads.isEmpty()) null else share(spreads.count { it <= 1 }, spreads.size),
            flawedWithProblems = share(flawedRuns.count { it.problemCount > 0 }, flawedRuns.size),
            misses = misses
        )
    }

    private fun share(part: Int, whole: Int): Double = if (whole == 0) 0.0 else part.toDouble() / whole
}
