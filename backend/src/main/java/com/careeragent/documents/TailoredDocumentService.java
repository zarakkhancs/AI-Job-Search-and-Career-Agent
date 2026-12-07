package com.careeragent.documents;

import com.careeragent.extraction.SkillExtractor;
import com.careeragent.extraction.SourceVerifier;
import com.careeragent.llm.LLMClient;
import com.careeragent.llm.LLMException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates a tailored summary and cover letter with the LLM, then runs a deterministic
 * factual check: any job skill that appears in the output but not in the resume is flagged.
 */
public class TailoredDocumentService {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern REQUIRED_YEARS = Pattern.compile("(?i)\\b(\\d+)\\s*\\+\\s*years?\\b");
    private static final Pattern RESUME_YEARS = Pattern.compile("(?i)\\b(\\d+)\\s*\\+?\\s*years?\\b");
    private static final List<String> STRENGTH_WORDS = List.of(
            "leadership", "management", "expertise", "expert", "track record", "extensive", "proven");
    private static final String AUDIT_UNAVAILABLE = "Audit unavailable, verify manually.";

    private final LLMClient llm;
    private final SkillExtractor extractor;

    public TailoredDocumentService(LLMClient llm, SkillExtractor extractor) {
        this.llm = llm;
        this.extractor = extractor;
    }

    public TailoredDocument tailor(String resume, String job) throws LLMException {
        if (resume == null || resume.isBlank()) {
            throw new IllegalArgumentException("Resume text must not be blank.");
        }
        if (job == null || job.isBlank()) {
            throw new IllegalArgumentException("Job posting text must not be blank.");
        }
        List<String> jobSkills = extractor.extract(job).verified();
        JsonNode doc = parse(llm.generate(buildPrompt(resume, job)));
        String summary = field(doc, "summary");
        String coverLetter = field(doc, "coverLetter");
        String generated = summary + "\n" + coverLetter;

        List<String> supported = new ArrayList<>();
        LinkedHashSet<String> flagged = new LinkedHashSet<>();
        for (String skill : jobSkills) {
            if (!SourceVerifier.isSupported(skill, generated)) {
                continue;
            }
            if (SourceVerifier.isSupported(skill, resume)) {
                supported.add(skill);
            } else {
                flagged.add(skill);
            }
        }
        flagUnsupportedStrengthWords(generated, resume, flagged);
        flagUnmetExperienceRequirement(job, resume, flagged);
        flagged.addAll(auditClaims(resume, job, generated));
        return new TailoredDocument(summary, coverLetter, List.copyOf(supported), List.copyOf(flagged));
    }

    String buildPrompt(String resume, String job) {
        return String.join("\n",
                "Write a tailored resume summary (3 sentences) and a short cover letter for the job below.",
                "Use ONLY facts that appear in the resume. Do not claim any skill, employer,",
                "degree or experience that the resume does not contain. Never strengthen a claim",
                "beyond the resume's wording; preserve its level of responsibility and expertise.",
                "Respond with a JSON object only, with string keys \"summary\" and \"coverLetter\".",
                "Resume:",
                resume,
                "Job posting:",
                job);
    }

    private static void flagUnsupportedStrengthWords(String generated, String resume, LinkedHashSet<String> flagged) {
        String lowerGenerated = generated.toLowerCase(java.util.Locale.ROOT);
        for (String term : STRENGTH_WORDS) {
            if (containsTerm(lowerGenerated, term)
                    && !containsTerm(resume.toLowerCase(java.util.Locale.ROOT), term)) {
                flagged.add("Possible overstated claim: " + term);
            }
        }
    }

    private static boolean containsTerm(String text, String term) {
        return Pattern.compile("(?i)(?<![\\p{L}\\p{N}])" + Pattern.quote(term)
                + "(?![\\p{L}\\p{N}])").matcher(text).find();
    }

    private static void flagUnmetExperienceRequirement(String job, String resume, LinkedHashSet<String> flagged) {
        Matcher required = REQUIRED_YEARS.matcher(job);
        int minimumYears = 0;
        while (required.find()) {
            minimumYears = Math.max(minimumYears, Integer.parseInt(required.group(1)));
        }
        if (minimumYears == 0) {
            return;
        }
        Matcher documented = RESUME_YEARS.matcher(resume);
        int resumeYears = 0;
        while (documented.find()) {
            resumeYears = Math.max(resumeYears, Integer.parseInt(documented.group(1)));
        }
        if (resumeYears < minimumYears) {
            flagged.add("Job requires " + minimumYears + "+ years of experience; resume does not establish that duration.");
        }
    }

    private List<String> auditClaims(String resume, String job, String generated) {
        try {
            String response = llm.generate(buildAuditPrompt(resume, job, generated));
            int start = response == null ? -1 : response.indexOf('[');
            int end = response == null ? -1 : response.lastIndexOf(']');
            if (start < 0 || end < start) {
                return List.of(AUDIT_UNAVAILABLE);
            }
            JsonNode root = MAPPER.readTree(response.substring(start, end + 1));
            if (root == null || !root.isArray()) {
                return List.of(AUDIT_UNAVAILABLE);
            }
            List<String> claims = new ArrayList<>();
            for (JsonNode item : root) {
                if (!item.isTextual()) {
                    return List.of(AUDIT_UNAVAILABLE);
                }
                String claim = item.asText("").trim();
                if (!claim.isEmpty()) {
                    claims.add(claim);
                }
            }
            return claims;
        } catch (Exception ignored) {
            return List.of(AUDIT_UNAVAILABLE);
        }
    }

    String buildAuditPrompt(String resume, String job, String generated) {
        return String.join("\n",
                "Audit the generated summary and cover letter against the resume and job posting.",
                "Return a JSON array of concise unsupported or overstated claims, including job",
                "requirements not demonstrated by the resume. Flag wording stronger than the resume,",
                "including leadership, management, expertise, and numeric years requirements.",
                "Do not infer experience duration from a season or year alone. Return [] if none.",
                "Return only a JSON array of strings.",
                "Resume:", resume,
                "Job posting:", job,
                "Generated summary and cover letter:", generated);
    }

    private static JsonNode parse(String raw) {
        String text = raw == null ? "" : raw;
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new DocumentException("Document response contained no JSON object.");
        }
        try {
            return MAPPER.readTree(text.substring(start, end + 1));
        } catch (JsonProcessingException e) {
            throw new DocumentException("Document response was not valid JSON.", e);
        }
    }

    private static String field(JsonNode node, String name) {
        String value = node.path(name).asText("").trim();
        if (value.isEmpty()) {
            throw new DocumentException("Document response was missing '" + name + "'.");
        }
        return value;
    }
}
