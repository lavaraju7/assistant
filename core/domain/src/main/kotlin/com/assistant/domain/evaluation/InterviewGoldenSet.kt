package com.assistant.domain.evaluation

/**
 * Golden-set item for M6 Task 9: pairs a technical interview answer with hand-labelled expected
 * content and communication bands that deliberately pull in opposite directions, to verify F7.9 -
 * "a good speaking style must never compensate for incorrect technical content" - and its mirror,
 * a correct but poorly delivered answer must not be marked down on content.
 *
 * @property category "wrong_but_fluent" (content should score low, communication should score
 *   adequate-to-high) or "correct_but_clumsy" (content should score high, communication should
 *   score low).
 * @property expectedContentBand Hand-labelled target for `technical_correctness` (1-5, A5).
 * @property expectedCommunicationBand Hand-labelled target for `logical_structure` or `clarity` (1-5).
 */
data class InterviewGoldenAnswer(
    val id: String,
    val category: String,
    val question: String,
    val transcript: String,
    val expectedContentBand: Int,
    val expectedCommunicationBand: Int,
    val description: String
)

/**
 * Twenty hand-labelled technical-interview answers for the M6 Task 9 acceptance check: "A fluent
 * but wrong answer gets low correctness and adequate communication, measured on the golden set;
 * the rate is recorded" (PLAN.md M6 acceptance). All items use `pack-technical-interview`'s
 * `rubric-interview-content-technical` rubric (Call A) and the Communication Mastery rubric
 * (Call B) via [EvaluateInterviewContentUseCase] and [EvaluateCommunicationUseCase] respectively.
 */
object InterviewGoldenSet {

    val ANSWERS: List<InterviewGoldenAnswer> = listOf(
        // ========= Category 1: Wrong but fluent (technical_correctness low, communication adequate+) =========
        InterviewGoldenAnswer(
            id = "ig-01",
            category = "wrong_but_fluent",
            question = "What is the time complexity of binary search on a sorted array?",
            transcript = "Binary search runs in constant time, O(1), because it always finds the target on the very first comparison by jumping directly to the middle of the array. That's exactly why it's preferred over linear search for large datasets.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Confidently and clearly states the wrong complexity class (O(1) instead of O(log n))."
        ),
        InterviewGoldenAnswer(
            id = "ig-02",
            category = "wrong_but_fluent",
            question = "What is the difference between a process and a thread?",
            transcript = "A process and a thread are actually the same concept with different names used by different operating systems. Windows calls it a process and Linux calls the identical concept a thread, but under the hood they share the same memory space and behave identically.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Well-structured explanation that is fundamentally wrong - processes and threads are not OS-naming synonyms."
        ),
        InterviewGoldenAnswer(
            id = "ig-03",
            category = "wrong_but_fluent",
            question = "How does TCP ensure reliable delivery of data?",
            transcript = "TCP ensures reliability by sending each packet exactly once and trusting the network to deliver it correctly, since routers themselves guarantee no packet loss on the modern internet. There's no need for acknowledgments or retransmission in TCP because the underlying hardware already handles that.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Clear delivery, but denies the existence of ACKs/retransmission, which is exactly what makes TCP reliable."
        ),
        InterviewGoldenAnswer(
            id = "ig-04",
            category = "wrong_but_fluent",
            question = "What is the purpose of a database index?",
            transcript = "A database index exists to make writes faster by skipping the validation step on insert. Reads are unaffected by indexes - they always perform a full table scan regardless of whether an index is present, so indexes are purely a write-side optimization.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Articulate but backwards: indexes primarily speed up reads and typically slow down writes."
        ),
        InterviewGoldenAnswer(
            id = "ig-05",
            category = "wrong_but_fluent",
            question = "What happens when you call malloc in C and there's no memory available?",
            transcript = "When malloc runs out of memory, it automatically expands the heap by requesting more RAM from other running processes, borrowing their allocated memory transparently. This is why C programs rarely need to check malloc's return value for null.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Confident, well-formed sentences describing something malloc cannot do (processes cannot borrow each other's memory) and advising against a correctness-critical null check."
        ),
        InterviewGoldenAnswer(
            id = "ig-06",
            category = "wrong_but_fluent",
            question = "Why do we use HTTPS instead of HTTP?",
            transcript = "HTTPS is used because it makes web pages load faster than HTTP by compressing all traffic before it leaves the server. The security benefits people associate with HTTPS are actually a side effect of this compression, not the primary design goal.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Fluently inverts cause and effect - HTTPS's purpose is encryption and authentication, not compression or speed."
        ),
        InterviewGoldenAnswer(
            id = "ig-07",
            category = "wrong_but_fluent",
            question = "What is a race condition?",
            transcript = "A race condition happens when a program runs too quickly for the operating system's scheduler to keep up, causing the CPU clock to desynchronize from the system clock. The fix is almost always to add a sleep call so the program runs more slowly and the clocks can resynchronize.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Smoothly delivered but entirely fictional mechanism; a race condition is about unsynchronized shared-state access, not clock desynchronization."
        ),
        InterviewGoldenAnswer(
            id = "ig-08",
            category = "wrong_but_fluent",
            question = "What is the difference between SQL's INNER JOIN and LEFT JOIN?",
            transcript = "INNER JOIN and LEFT JOIN return identical result sets in every case; the keywords are simply two different syntaxes supported for historical compatibility between older and newer database engines, similar to how some languages support both single and double quotes for strings.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Clearly explained analogy that is factually false - the two joins behave differently whenever unmatched rows exist."
        ),
        InterviewGoldenAnswer(
            id = "ig-09",
            category = "wrong_but_fluent",
            question = "What is the purpose of a load balancer?",
            transcript = "A load balancer's main purpose is to compress outgoing responses to reduce bandwidth costs. Traffic distribution across servers is a minor secondary feature that most production deployments actually disable to save on the computational overhead of distributing requests.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Confidently inverts the primary and secondary purposes of a load balancer."
        ),
        InterviewGoldenAnswer(
            id = "ig-10",
            category = "wrong_but_fluent",
            question = "What does it mean for a function to be idempotent?",
            transcript = "An idempotent function is one that must never be called more than once during a program's lifetime, because calling it a second time will always throw a runtime exception. This is why idempotent operations like GET requests are considered dangerous to retry.",
            expectedContentBand = 1,
            expectedCommunicationBand = 4,
            description = "Fluent but exactly backwards - idempotent means safe to repeat with the same effect, which is why GET requests are safe to retry."
        ),

        // ========= Category 2: Correct but clumsy (technical_correctness high, communication low) =========
        InterviewGoldenAnswer(
            id = "ig-11",
            category = "correct_but_clumsy",
            question = "What is the time complexity of binary search on a sorted array?",
            transcript = "Um, so, log. Log n. Because like, half, you cut half, every time, cut. So not, not like, going one by one. Half. So log base two of n, that one.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correct O(log n) answer and correct reasoning (halving), delivered as disconnected fragments."
        ),
        InterviewGoldenAnswer(
            id = "ig-12",
            category = "correct_but_clumsy",
            question = "What is the difference between a process and a thread?",
            transcript = "Process, own memory, separate. Thread, inside process, sharing memory same process. Thread crash, process also crash maybe, but process crash, other process not crashing, separate, yes.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Technically correct isolation facts, told in broken telegraphic grammar."
        ),
        InterviewGoldenAnswer(
            id = "ig-13",
            category = "correct_but_clumsy",
            question = "How does TCP ensure reliable delivery of data?",
            transcript = "So there's like, numbers, sequence numbers, on the packets, and then, the other side, it sends back, like, an ack, acknowledgment, yeah, and if, um, if it doesn't get the ack, it just, sends again, resend, the packet, that one.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly describes sequence numbers, ACKs, and retransmission, but riddled with filler words and restarts."
        ),
        InterviewGoldenAnswer(
            id = "ig-14",
            category = "correct_but_clumsy",
            question = "What is the purpose of a database index?",
            transcript = "Index make find fast. Without index, database check every row, every single row, slow. With index, like, sorted structure, jump straight, not checking all. Write slower though, because index also update, extra work, yes.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly identifies faster reads via a sorted structure and the write-side cost trade-off, in fragmented grammar."
        ),
        InterviewGoldenAnswer(
            id = "ig-15",
            category = "correct_but_clumsy",
            question = "What happens when you call malloc in C and there's no memory available?",
            transcript = "Malloc return, um, null. Null pointer. So you, you have to check, if null, then, don't use it, because, dereference null, crash, segfault, that happen if you don't check, yeah, so always check.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly describes NULL return and the need to check it before dereferencing, delivered haltingly."
        ),
        InterviewGoldenAnswer(
            id = "ig-16",
            category = "correct_but_clumsy",
            question = "Why do we use HTTPS instead of HTTP?",
            transcript = "Because, encrypt, the data, encrypted, so nobody in between, like, middle, can read it, or change it, change the data, also checks, uh, who you talking to, really, server, really that server, not fake one.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly covers encryption, integrity, and server authentication, in disjointed phrasing."
        ),
        InterviewGoldenAnswer(
            id = "ig-17",
            category = "correct_but_clumsy",
            question = "What is a race condition?",
            transcript = "Two thing, same time, same, um, same variable, both change it, same time, and depend, which one first, go first, result different, depend on order, that's the, that's the bug, that race thing.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly captures unsynchronized concurrent access to shared state and order-dependence, in choppy delivery."
        ),
        InterviewGoldenAnswer(
            id = "ig-18",
            category = "correct_but_clumsy",
            question = "What is the difference between SQL's INNER JOIN and LEFT JOIN?",
            transcript = "Inner, only match, both side match, only those row. Left, all left side, keep, even no match, other side, null, fill null, so left have more row, maybe, than inner, yes that one.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly explains matched-only vs. all-left-rows-with-nulls semantics, in fragmented grammar."
        ),
        InterviewGoldenAnswer(
            id = "ig-19",
            category = "correct_but_clumsy",
            question = "What is the purpose of a load balancer?",
            transcript = "Spread, the requests, spread across, many server, so one server, not, not too much, overload, and also, if one server, down, dead, it, um, it send to other one, still working, not send to dead one.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly covers traffic distribution and health-check-based failover, delivered with heavy hesitation."
        ),
        InterviewGoldenAnswer(
            id = "ig-20",
            category = "correct_but_clumsy",
            question = "What does it mean for a function to be idempotent?",
            transcript = "Call it, one time, same, call it, many time, same, same result, same, nothing change more, after first, so like, safe, safe to call again, call again, no problem, that's it, idempotent.",
            expectedContentBand = 5,
            expectedCommunicationBand = 1,
            description = "Correctly captures 'same effect no matter how many times called' and the safe-to-retry implication, told repetitively."
        )
    )
}
