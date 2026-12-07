package com.careeragent.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.careeragent.extraction.SkillExtractor;
import com.careeragent.llm.LLMClient;
import com.careeragent.llm.LLMException;
import java.util.List;
import org.junit.jupiter.api.Test;

class TailoredDocumentServiceTest {
    private static final String RESUME = "Built REST services in Java and SQL at a campus startup.";
    private static final String JOB = "We need Java, SQL and Docker experience.";
    private static final String JOB_SKILLS = "[\"Java\",\"SQL\",\"Docker\"]";

    @FunctionalInterface
    private interface AuditResponse {
        String generate() throws LLMException;
    }

    /** Answers extraction, writing, and audit prompts with deterministic responses. */
    private static TailoredDocumentService service(String documentJson) {
        return service(documentJson, () -> "[]");
    }

    private static TailoredDocumentService service(String documentJson, AuditResponse auditResponse) {
        LLMClient llm = prompt -> {
            if (prompt.startsWith("Extract")) {
                return JOB_SKILLS;
            }
            if (prompt.startsWith("Audit")) {
                return auditResponse.generate();
            }
            return documentJson;
        };
        return new TailoredDocumentService(llm, new SkillExtractor(llm));
    }

    @Test
    void flagsASkillTheResumeDoesNotContain() throws Exception {
        String doc = "{\"summary\":\"Java and SQL developer.\","
                + "\"coverLetter\":\"I have Java, SQL and Docker experience.\"}";
        TailoredDocument d = service(doc).tailor(RESUME, JOB);
        assertEquals(List.of("Java", "SQL"), d.supportedSkills());
        assertEquals(List.of("Docker"), d.flaggedSkills());
    }

    @Test
    void flagsNothingWhenOutputStaysWithinTheResume() throws Exception {
        String doc = "{\"summary\":\"Java and SQL developer.\","
                + "\"coverLetter\":\"I built REST services and want to learn more.\"}";
        TailoredDocument d = service(doc).tailor(RESUME, JOB);
        assertEquals(List.of("Java", "SQL"), d.supportedSkills());
        assertTrue(d.flaggedSkills().isEmpty());
    }

    @Test
    void flagsLeadershipAndManagementWordingStrongerThanLedAProject() throws Exception {
        String resume = "Led a project during a campus internship.";
        String job = "Project management experience preferred.";
        String doc = "{\"summary\":\"Track record of leadership and project management expertise.\","
                + "\"coverLetter\":\"I led a project during my internship.\"}";

        TailoredDocument result = service(doc).tailor(resume, job);

        assertTrue(result.flaggedSkills().contains("Possible overstated claim: leadership"));
        assertTrue(result.flaggedSkills().contains("Possible overstated claim: management"));
        assertTrue(result.flaggedSkills().contains("Possible overstated claim: expertise"));
    }

    @Test
    void flagsTwoPlusYearsWhenResumeOnlyShowsSummer2021Internship() throws Exception {
        String resume = "Software engineering intern, Summer 2021.";
        String job = "Requires 2+ years of professional software engineering experience.";
        String doc = "{\"summary\":\"Software engineering intern.\","
                + "\"coverLetter\":\"I am interested in this role.\"}";

        TailoredDocument result = service(doc).tailor(resume, job);

        assertTrue(result.flaggedSkills().contains(
                "Job requires 2+ years of experience; resume does not establish that duration."));
    }

    @Test
    void resumeWithThreeYearsDoesNotGetFlaggedForTwoPlusYears() throws Exception {
        String resume = "Software engineer with 3 years of professional experience.";
        String job = "Requires 2+ years of professional software engineering experience.";
        String doc = "{\"summary\":\"Software engineer with 3 years of experience.\","
                + "\"coverLetter\":\"I am interested in this role.\"}";

        TailoredDocument result = service(doc).tailor(resume, job);

        assertTrue(result.flaggedSkills().stream().noneMatch(flag -> flag.contains("years of experience")));
    }

    @Test
    void auditAcceptsFencedJsonWithSurroundingText() throws Exception {
        TailoredDocument result = service(documentWithDocker(),
                () -> "Audit results:\n```json\n[\"Unsupported audit claim\"]\n```\nDone.")
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Unsupported audit claim"));
        assertTrue(!result.flaggedSkills().contains("Audit unavailable, verify manually."));
    }

    @Test
    void nonArrayAuditResponseReturnsUnauditedResultAndManualReviewNote() throws Exception {
        TailoredDocument result = service(documentWithDocker(), () -> "{\"claim\":\"none\"}")
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Docker"));
        assertTrue(result.flaggedSkills().contains("Audit unavailable, verify manually."));
    }

    @Test
    void auditClaimsAreAddedToFlaggedList() throws Exception {
        TailoredDocument result = service(documentWithDocker(),
                () -> "[\"Summary overstates the level of experience\",\"Unmet requirement: two years\"]")
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Summary overstates the level of experience"));
        assertTrue(result.flaggedSkills().contains("Unmet requirement: two years"));
    }

    @Test
    void auditExceptionReturnsUnauditedResultAndManualReviewNote() throws Exception {
        TailoredDocument result = service(documentWithDocker(),
                () -> { throw new LLMException("audit unavailable"); })
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Docker"));
        assertTrue(result.flaggedSkills().contains("Audit unavailable, verify manually."));
    }

    @Test
    void invalidAuditJsonReturnsUnauditedResultAndManualReviewNote() throws Exception {
        TailoredDocument result = service(documentWithDocker(), () -> "not json")
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Docker"));
        assertTrue(result.flaggedSkills().contains("Audit unavailable, verify manually."));
    }

    @Test
    void auditTimeoutLikeExceptionReturnsUnauditedResultAndManualReviewNote() throws Exception {
        TailoredDocument result = service(documentWithDocker(),
                () -> { throw new LLMException("request timed out"); })
                .tailor(RESUME, JOB);

        assertTrue(result.flaggedSkills().contains("Docker"));
        assertTrue(result.flaggedSkills().contains("Audit unavailable, verify manually."));
    }

    private static String documentWithDocker() {
        return "{\"summary\":\"Java and SQL developer.\","
                + "\"coverLetter\":\"I have Java, SQL and Docker experience.\"}";
    }

    @Test
    void rejectsResponseThatIsNotJson() {
        assertThrows(DocumentException.class, () -> service("no idea").tailor(RESUME, JOB));
    }

    @Test
    void rejectsResponseMissingACoverLetter() {
        assertThrows(DocumentException.class,
                () -> service("{\"summary\":\"Only a summary.\"}").tailor(RESUME, JOB));
    }

    @Test
    void rejectsBlankInput() {
        assertThrows(IllegalArgumentException.class, () -> service("{}").tailor("  ", JOB));
        assertThrows(IllegalArgumentException.class, () -> service("{}").tailor(RESUME, ""));
    }
}
