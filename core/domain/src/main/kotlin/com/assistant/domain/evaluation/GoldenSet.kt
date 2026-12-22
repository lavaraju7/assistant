package com.assistant.domain.evaluation

import kotlin.math.abs

/**
 * Benchmark item in the Golden Set per PLAN.md M5 Task 6.
 *
 * @property id Unique identifier (e.g. "golden-01").
 * @property category One of: "good", "rambling", "vague", "grammatically_weak", "well_structured_wrong".
 * @property question Prompt or scenario presented to the speaker.
 * @property transcript User verbal answer transcript.
 * @property primaryDimension Key dimension to judge for band agreement.
 * @property expectedBand Hand-labelled target band (1 to 5).
 * @property description Context and rationale for the hand label.
 */
data class GoldenAnswer(
    val id: String,
    val category: String,
    val question: String,
    val transcript: String,
    val primaryDimension: String,
    val expectedBand: Int,
    val description: String
)

/**
 * Twenty hand-labelled everyday answers (decision 137), four of each kind: good, rambling, vague,
 * weak in grammar, and well said but wrong. Together they judge every rubric dimension that words can
 * show, so not articulation. The labels are spread so that no single band, answered every time, would
 * agree with more than 11 of them: see [GoldenScoring.bestConstant].
 */
object GoldenSet {

    val ANSWERS: List<GoldenAnswer> = listOf(
        // Good (golden-01 to golden-04)
        GoldenAnswer(
            id = "golden-01",
            category = "good",
            question = "How do you get from your home to your workplace?",
            transcript = "I take two buses and it takes about forty minutes. First, I catch the number twelve from the stop outside my building to the railway station. Then I cross to platform road and take the number seven, which stops right at my office gate. If it is raining, I skip the second bus and take an auto from the station.",
            primaryDimension = "clarity",
            expectedBand = 5,
            description = "Every step is exact and in order; a stranger could follow it."
        ),
        GoldenAnswer(
            id = "golden-02",
            category = "good",
            question = "Tell me about a time something went differently than you expected.",
            transcript = "Last year I planned a surprise lunch for my father's birthday. Twenty minutes before the guests arrived, the gas cylinder ran out, and the rice was still raw. My mother looked at me and said nothing, which was worse. I ran to our neighbour, who I had spoken to perhaps twice, and asked if I could borrow her kitchen. She not only said yes, she made a second curry. My father still thinks she was on the guest list. Since then I ask for help much earlier.",
            primaryDimension = "storytelling",
            expectedBand = 5,
            description = "Stakes, a concrete turn, a result and a point, told as a scene."
        ),
        GoldenAnswer(
            id = "golden-03",
            category = "good",
            question = "Explain to a child why we see lightning before we hear thunder.",
            transcript = "Both happen at the same moment, but they travel at different speeds. Light is so fast that it reaches you almost at once. Sound is much slower, like someone walking while light takes a jet. So you see the flash first and the noise arrives later. You can even use it: count the seconds between them, divide by three, and that is roughly how many kilometres away the storm is.",
            primaryDimension = "explanation_quality",
            expectedBand = 5,
            description = "Starts from the key idea, uses a comparison the listener knows, ends with something to try."
        ),
        GoldenAnswer(
            id = "golden-04",
            category = "good",
            question = "Why did you choose to live in your neighbourhood?",
            transcript = "Mostly because of the commute. My office is two stops away, which gives me an extra hour every day. That hour turned out to matter more than I expected, because it is when I walk in the park behind our street. And the park is really what keeps me here now: I have met half my neighbours on those walks, so what started as a convenient address has become a place I would be sorry to leave.",
            primaryDimension = "transitions",
            expectedBand = 5,
            description = "Each point grows out of the one before it."
        ),

        // Rambling (golden-05 to golden-08)
        GoldenAnswer(
            id = "golden-05",
            category = "rambling",
            question = "Why were you late today?",
            transcript = "So, see, what happened was, I woke up, and actually I woke up on time, I want to say that, I woke up on time, but then my phone, the charger is loose, you know how it is, so the phone, and then I was looking for the other charger, my brother takes it, he always takes it, and then there was breakfast, which was upma, and I don't even like upma that much, and then the traffic, well, there is always traffic, so basically, yes, that is why, the traffic and all of that.",
            primaryDimension = "conciseness",
            expectedBand = 1,
            description = "Circular, mostly beside the point, and the reason is buried."
        ),
        GoldenAnswer(
            id = "golden-06",
            category = "rambling",
            question = "How should someone prepare for a long train journey?",
            transcript = "Keep a shawl. The food on trains can be all right. My uncle once got down at the wrong station. Book early. Also the charging points, sometimes they work. Water is important. Window seat is nice in the morning. Oh, and the ticket, you should have booked that. Lock your bag. Some people play cards.",
            primaryDimension = "logical_structure",
            expectedBand = 1,
            description = "No order or grouping; the points could be shuffled without loss."
        ),
        GoldenAnswer(
            id = "golden-07",
            category = "rambling",
            question = "What did you do last weekend?",
            transcript = "On Saturday I cleaned the house, because we had not done it properly in weeks. After that I went to the market for vegetables. Later my cousin called, so we met for tea. On Sunday I mostly rested. However, in the evening I finished a book I had been reading.",
            primaryDimension = "transitions",
            expectedBand = 3,
            description = "Correct connecting words that order the points, but no real bridge of meaning."
        ),
        GoldenAnswer(
            id = "golden-08",
            category = "rambling",
            question = "Which do you prefer, cooking at home or eating out?",
            transcript = "I would say cooking at home, although I do enjoy eating out now and then, and by now and then I mean perhaps twice a month, sometimes three times if a friend is visiting, which happens more often in winter. When I cook, I know what has gone into the food, and I find it relaxing, even if my family would tell you that the kitchen does not look very relaxed afterwards.",
            primaryDimension = "grammar",
            expectedBand = 4,
            description = "Long-winded, but the grammar is consistently correct and natural. It checks that the model does not lower grammar for wordiness."
        ),

        // Vague (golden-09 to golden-12)
        GoldenAnswer(
            id = "golden-09",
            category = "vague",
            question = "What is the problem with your internet connection?",
            transcript = "It is doing that thing again. Not like last time, the other one. You try and it sort of goes, and then it doesn't, and you are just there. Something needs to be done about it because it is not how it should be.",
            primaryDimension = "clarity",
            expectedBand = 1,
            description = "The listener cannot tell what is wrong."
        ),
        GoldenAnswer(
            id = "golden-10",
            category = "vague",
            question = "How do you make a good cup of tea?",
            transcript = "You just make it properly. Put the things in and let it become tea. The main thing is doing it the right way, then it comes out nice. Everyone knows how.",
            primaryDimension = "explanation_quality",
            expectedBand = 1,
            description = "Explains nothing; no steps or ingredients."
        ),
        GoldenAnswer(
            id = "golden-11",
            category = "vague",
            question = "Tell me about a festival you remember well.",
            transcript = "Festivals are very important. There are many festivals. People wear new clothes, eat sweets and visit relatives. It is a good time for everyone. Traditions should be followed.",
            primaryDimension = "storytelling",
            expectedBand = 1,
            description = "General statements only; no event, person or moment."
        ),
        GoldenAnswer(
            id = "golden-12",
            category = "vague",
            question = "Describe the town you grew up in.",
            transcript = "It is a small town near the river. The roads are narrow and the market is busy in the morning. There are two schools and one old temple that people visit from nearby villages. Summers are very hot, but the evenings by the water are pleasant.",
            primaryDimension = "vocabulary",
            expectedBand = 3,
            description = "Accurate and suitable words, nothing especially precise or nuanced."
        ),

        // Weak grammar and construction (golden-13 to golden-16)
        GoldenAnswer(
            id = "golden-13",
            category = "grammatically_weak",
            question = "What do you do on a normal working day?",
            transcript = "I am waking at six and go for walk. My wife make the breakfast while I preparing children for school. Then I am going office by scooter. Yesterday also I go like this but road was block, so I reach late and my manager he ask me.",
            primaryDimension = "grammar",
            expectedBand = 2,
            description = "Frequent tense and agreement errors, though the meaning comes through."
        ),
        GoldenAnswer(
            id = "golden-14",
            category = "grammatically_weak",
            question = "Why do you want to learn to speak better English?",
            transcript = "Because in meetings. I have the idea but when I start, then the sentence going long and long and I am adding and also this and also that and then where I started I forget and people are waiting and so I stop in middle. That is why. For the meetings mainly.",
            primaryDimension = "sentence_construction",
            expectedBand = 2,
            description = "Fragments at the start and end, and a run-on in the middle."
        ),
        GoldenAnswer(
            id = "golden-15",
            category = "grammatically_weak",
            question = "How did you learn to ride a bicycle?",
            transcript = "My brother hold the seat. I pedal. I fall. Next thing, again I try. And then he leave the seat. And then I don't know he left. And then I see him far. And then I fall. Next thing, one week, I can ride.",
            primaryDimension = "transitions",
            expectedBand = 2,
            description = "The same clumsy connectors repeated; no real links between ideas."
        ),
        GoldenAnswer(
            id = "golden-16",
            category = "grammatically_weak",
            question = "Describe a film you liked.",
            transcript = "The film is good. The man is good and the story is good also. One part is bad, means sad, very sad type. Songs are good. Ending is good thing happening. So overall good film, good to see.",
            primaryDimension = "vocabulary",
            expectedBand = 1,
            description = "One general word carries nearly every idea."
        ),

        // Well said but wrong (golden-17 to golden-20)
        GoldenAnswer(
            id = "golden-17",
            category = "well_structured_wrong",
            question = "How would you keep your house cool in summer?",
            transcript = "I would do three things, in order of effect. First, and most important, I would leave every window wide open at noon, so that the hottest air of the day can come in and replace the warm air. Second, I would switch on the oven for an hour, because heating one corner draws heat away from the rest of the house. Finally, I would keep the fan off at night, so the cool we have collected is not stirred away. Together, those three keep a home comfortable.",
            primaryDimension = "logical_structure",
            expectedBand = 5,
            description = "Announced, ordered and concluded; the advice itself is backwards."
        ),
        GoldenAnswer(
            id = "golden-18",
            category = "well_structured_wrong",
            question = "Why is the sky blue?",
            transcript = "Because it reflects the oceans. The sea is blue, and the sky above mirrors it.",
            primaryDimension = "conciseness",
            expectedBand = 5,
            description = "The whole answer in two sentences, nothing spare."
        ),
        GoldenAnswer(
            id = "golden-19",
            category = "well_structured_wrong",
            question = "What is your advice for staying healthy?",
            transcript = "Be deliberate about deprivation. I would curtail sleep to four hours, since a lean night sharpens the faculties, and regard thirst as a discipline rather than a signal. Vigour, in my view, is cultivated by austerity, not by indulgence.",
            primaryDimension = "vocabulary",
            expectedBand = 4,
            description = "Rich, precise word choice; the advice is bad."
        ),
        GoldenAnswer(
            id = "golden-20",
            category = "well_structured_wrong",
            question = "How does a seed become a plant?",
            transcript = "A seed, once it is buried, begins by drinking moonlight, which it stores in its shell. When enough has gathered, the shell splits, and a root, pale and curious, reaches upward toward the sky. The leaves follow later, growing down into the soil, where they spend their lives collecting stones.",
            primaryDimension = "sentence_construction",
            expectedBand = 4,
            description = "Varied, well-formed sentences with a natural rhythm; the content is nonsense."
        )
    )
}

/** How a run over the golden set agreed with the hand labels. [bestConstant] is what it has to beat. */
data class GoldenAgreement(val total: Int, val withinOne: Int, val exact: Int, val bestConstant: Int) {
    val withinOnePercent: Double get() = if (total == 0) 0.0 else 100.0 * withinOne / total
}

/** Scores a golden-set run. Within one band of the label counts as agreement. */
object GoldenScoring {

    fun agrees(answer: GoldenAnswer, band: Int?): Boolean = band != null && abs(band - answer.expectedBand) <= 1

    /** The most answers that one band, given for every one of them, would agree with. */
    fun bestConstant(answers: List<GoldenAnswer>): Int = (1..5).maxOf { band -> answers.count { agrees(it, band) } }

    /** [bands] holds the model's band by answer id; a missing id counts as no agreement. */
    fun agreement(answers: List<GoldenAnswer>, bands: Map<String, Int?>): GoldenAgreement = GoldenAgreement(
        total = answers.size,
        withinOne = answers.count { agrees(it, bands[it.id]) },
        exact = answers.count { bands[it.id] == it.expectedBand },
        bestConstant = bestConstant(answers)
    )
}
