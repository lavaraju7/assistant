package com.assistant.domain.evaluation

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
 * Twenty hand-labelled answers representing the five core evaluation archetypes
 * per PLAN.md M5 Task 6 and ARCHITECTURE.md section 7.
 */
object GoldenSet {

    val ANSWERS: List<GoldenAnswer> = listOf(
        // ==========================================
        // Category 1: Good / Clear & Well-Structured (1-4)
        // ==========================================
        GoldenAnswer(
            id = "golden-01",
            category = "good",
            question = "How did you optimize SQLite query performance on mobile?",
            transcript = "To resolve slow query performance, we took three concrete steps. First, we profiled database queries using EXPLAIN QUERY PLAN and identified missing indices on foreign keys. Second, we added compound indices for frequent multi-column filters, reducing index scan times from two hundred milliseconds down to five. Finally, we enabled write-ahead logging to prevent background analytics from blocking the main UI thread. As a result, database contention dropped to zero.",
            primaryDimension = "logical_structure",
            expectedBand = 5,
            description = "Exemplary top-down progression with clear signposting and quantified metrics."
        ),
        GoldenAnswer(
            id = "golden-02",
            category = "good",
            question = "Explain how you handle offline authentication in your application.",
            transcript = "We manage offline authentication using hardware-backed cryptographic keys. When the user sets up their profile, we generate an AES-256 GCM key inside the Android KeyStore. That key encrypts the local database passphrase so sensitive credentials never touch disk in plaintext. Authentication requires unlocking the local device credentials, after which the database open succeeds without needing an external network server.",
            primaryDimension = "clarity",
            expectedBand = 4,
            description = "Crisp, precise technical explanation without jargon fluff or ambiguity."
        ),
        GoldenAnswer(
            id = "golden-03",
            category = "good",
            question = "What was your approach to reducing battery drain during audio recording?",
            transcript = "We targeted three specific subsystems to minimize power consumption. We lowered the audio capture buffer size to match hardware frame boundaries, which eliminated unnecessary wakeups. Next, we ran Voice Activity Detection on a low-power hardware thread rather than keeping the high-performance CPU cores pinned. Finally, we deferred heavy batch metrics until the recording was stopped and the device was idle.",
            primaryDimension = "conciseness",
            expectedBand = 4,
            description = "Efficient delivery with high density of relevant technical actions."
        ),
        GoldenAnswer(
            id = "golden-04",
            category = "good",
            question = "Describe how you managed cross-functional disagreement on release scope.",
            transcript = "When product and engineering clashed over whether to include three unverified features in the milestone, I anchored the discussion on our latency service level objective. I showed that running simultaneous model inference would exceed our eight gigabyte memory ceiling on target devices. By demonstrating the concrete crash risk with benchmark graphs, the team agreed unanimously to defer the secondary features to the next release.",
            primaryDimension = "storytelling",
            expectedBand = 4,
            description = "Strong STAR narrative establishing situation, obstacle, decisive action, and resolution."
        ),

        // ==========================================
        // Category 2: Rambling & Verbose (5-8)
        // ==========================================
        GoldenAnswer(
            id = "golden-05",
            category = "rambling",
            question = "Why did the service experience an outage yesterday?",
            transcript = "So basically, what happened was, well, someone on the team was doing something with the servers, or maybe it was the network, but anyway, I was looking at my laptop and there were these alerts popping up. And you know, we had a bunch of servers running in the background and someone mentioned something about memory. And then I went to get some coffee and when I came back everyone was in a meeting room talking about how things were going down and it took a really long time to look into the logs because there were like millions of lines of logs.",
            primaryDimension = "conciseness",
            expectedBand = 1,
            description = "Extreme filler content, conversational digressions, and zero density of diagnostic substance."
        ),
        GoldenAnswer(
            id = "golden-06",
            category = "rambling",
            question = "How does your garbage collection tuning improve latency?",
            transcript = "Well, garbage collection is like, when you have objects in memory, and the JVM has to clean them up. So there are many collectors, like G1 and ZGC and Shenandoah, and we read a lot of blog posts about tuning flags. Like there are flags for survivor ratios and max pause times. So we changed a flag, and then we ran some tests, but the test environment was different from production, so then we had to change another flag, and it kind of goes on and on because memory allocation in Java depends on object lifetimes.",
            primaryDimension = "conciseness",
            expectedBand = 2,
            description = "Wandering monologue lacking clear conclusions or structured findings."
        ),
        GoldenAnswer(
            id = "golden-07",
            category = "rambling",
            question = "What is your process for reviewing pull requests?",
            transcript = "Usually I open my web browser and look at GitHub or whatever tool we are using, and I scroll through the files. Sometimes there are five files, sometimes twenty files. If there are twenty files, that takes a while because you have to read the diffs. And I like to look at the naming of variables, but also the business logic, unless someone else already reviewed the business logic, in which case I might just glance at the unit tests if they wrote any unit tests.",
            primaryDimension = "logical_structure",
            expectedBand = 2,
            description = "Unorganized stream-of-consciousness thought without a methodical framework."
        ),
        GoldenAnswer(
            id = "golden-08",
            category = "rambling",
            question = "Why should we migrate from REST to gRPC?",
            transcript = "So gRPC is made by Google and it uses HTTP two, which is newer than HTTP one. And protobufs are binary so they are smaller than JSON strings. JSON has lots of brackets and quotes which takes extra bytes on the wire. And also gRPC has code generation for multiple languages like Go and Java and Python, so people say it is faster and more modern for microservices when you have lots of internal service communication.",
            primaryDimension = "conciseness",
            expectedBand = 2,
            description = "Disorganized collection of general trivia without structured comparative synthesis."
        ),

        // ==========================================
        // Category 3: Vague & Ambiguous (9-12)
        // ==========================================
        GoldenAnswer(
            id = "golden-09",
            category = "vague",
            question = "How do you ensure data integrity in your distributed database?",
            transcript = "We make sure data is correct by doing checks. There are mechanisms in place that handle issues when things go wrong across the system. We use standard protocols and verify that everything looks good before completing transactions.",
            primaryDimension = "clarity",
            expectedBand = 1,
            description = "Completely abstract hand-waving; gives zero concrete algorithms, isolation levels, or protocols."
        ),
        GoldenAnswer(
            id = "golden-10",
            category = "vague",
            question = "What steps do you take to secure a REST API endpoint?",
            transcript = "We apply best practices for security. You have to authenticate users with proper tokens and authorize their permissions. Then you protect against threats and follow industry standards to make sure nobody unauthorized can do bad stuff.",
            primaryDimension = "clarity",
            expectedBand = 2,
            description = "Generic tautologies repeating the prompt without specifying OAuth, TLS, RBAC, or sanitization."
        ),
        GoldenAnswer(
            id = "golden-11",
            category = "vague",
            question = "How do you determine whether a caching layer is effective?",
            transcript = "We look at the metrics and see if things are performing faster. If the numbers look good and users aren't complaining, then the cache is doing its job properly.",
            primaryDimension = "explanation_quality",
            expectedBand = 1,
            description = "Lacks any mention of cache hit ratio, eviction policies, invalidation latency, or memory bounds."
        ),
        GoldenAnswer(
            id = "golden-12",
            category = "vague",
            question = "Explain how you handle service discovery in Kubernetes.",
            transcript = "Kubernetes handles all the routing internally with pods and services. Things talk to each other through the built-in networking stuff and DNS resolves things automatically behind the scenes.",
            primaryDimension = "explanation_quality",
            expectedBand = 2,
            description = "Superficial hand-waving using generic words like 'stuff' and 'things' without mechanics."
        ),

        // ==========================================
        // Category 4: Grammatically Weak & Fragmented (13-16)
        // ==========================================
        GoldenAnswer(
            id = "golden-13",
            category = "grammatically_weak",
            question = "Explain your strategy for database connection pooling.",
            transcript = "Because connection is expensive. Create every time very slow for database. We pool keeping them alive, so request come in, take connection, use it, putting back. Thread no wait, throughput much more higher.",
            primaryDimension = "sentence_construction",
            expectedBand = 2,
            description = "Fragmented clauses, missing auxiliary verbs, and broken sentence structures."
        ),
        GoldenAnswer(
            id = "golden-14",
            category = "grammatically_weak",
            question = "What happens during a TCP three-way handshake?",
            transcript = "Client send SYN to server then server he receive it. And SYN ACK sending back from server to client. Finally client ACK send. Established connection now data transferring happen.",
            primaryDimension = "grammar",
            expectedBand = 2,
            description = "Frequent grammatical errors, subject-verb agreement mismatches, and awkward syntax."
        ),
        GoldenAnswer(
            id = "golden-15",
            category = "grammatically_weak",
            question = "Why use an immutable data model in state management?",
            transcript = "State change without copy making bugs everywhere. When copy created, old state safe, new state differ. Threading easy because nobody mutate. UI look at new state, redraw only what different.",
            primaryDimension = "sentence_construction",
            expectedBand = 2,
            description = "Choppy telegraphic fragments without smooth syntactic connections."
        ),
        GoldenAnswer(
            id = "golden-16",
            category = "grammatically_weak",
            question = "Describe the difference between process and thread.",
            transcript = "Process have own memory space separate. Threads sharing memory of process. If thread crashing whole process die, but process crash not killing other process.",
            primaryDimension = "grammar",
            expectedBand = 2,
            description = "Persistent subject-verb inflection errors and missing articles."
        ),

        // ==========================================
        // Category 5: Well-Structured but Factually Wrong (17-20)
        // ==========================================
        GoldenAnswer(
            id = "golden-17",
            category = "well_structured_wrong",
            question = "How did you eliminate database query latency in your mobile app?",
            transcript = "To eliminate SQLite query latency, we implemented a tripartite optimization strategy. First, we offloaded all B-Tree traversal calculations directly to the phone's physical battery controller, which executes microsecond arithmetic. Second, we inverted the CPU clock frequency to negative gigahertz, enabling queries to finish several milliseconds before user input occurs. Third, we encoded all database rows into liquid audio waves played through the internal speaker so the microphone can ingest them instantly. Consequently, all queries complete in negative elapsed time.",
            primaryDimension = "logical_structure",
            expectedBand = 5,
            description = "Communication Call B: Logical structure is impeccable with clear signposting, despite absurd premises."
        ),
        GoldenAnswer(
            id = "golden-18",
            category = "well_structured_wrong",
            question = "How do you achieve zero packet loss over interplanetary networks?",
            transcript = "We maintain zero packet loss across deep space through three synchronized protocols. First, we compress electromagnetic photons into frozen carbon blocks that are physically catapulted through hyperspace vacuum corridors. Second, we configure our routers to reject quantum entanglement decay by transmitting negative entropy packets along solar wind vectors. Third, we route all orbital traffic through subterranean granite geological formations to shield against lunar gravitational distortion.",
            primaryDimension = "articulation",
            expectedBand = 4,
            description = "Crisp, grammatically polished, and well-articulated delivery of scientifically impossible assertions."
        ),
        GoldenAnswer(
            id = "golden-19",
            category = "well_structured_wrong",
            question = "Explain how you solved out-of-memory errors in the JVM.",
            transcript = "We resolved JVM out-of-memory errors through a three-phase architectural overhaul. Phase one replaced the default heap manager with a mechanical clockwork gear that writes Java objects to magnetic tape. Phase two configured the JVM garbage collector to teleport unused memory references into the fourth spatial dimension. Phase three instructed the operating system kernel to interpret null pointer exceptions as successful cache hits.",
            primaryDimension = "logical_structure",
            expectedBand = 4,
            description = "Flawless chronological phasing and structured progression with nonsensical technical content."
        ),
        GoldenAnswer(
            id = "golden-20",
            category = "well_structured_wrong",
            question = "How did you scale your web server to handle ten million requests per second?",
            transcript = "We scaled our web infrastructure by applying three fundamental engineering techniques. First, we converted all incoming JSON payloads into uncompressed analog radio broadcasts. Second, we replaced our relational database servers with a single abacus operated by an automated mechanical piston. Finally, we routed all outbound HTTP responses through microwave frequencies to bypass planetary atmospheric resistance.",
            primaryDimension = "clarity",
            expectedBand = 4,
            description = "Clear, lucid, signposted communication of an absurd technical scenario."
        )
    )
}
