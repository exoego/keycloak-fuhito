package net.exoego.keycloak.fuhito.service;

import java.time.LocalDate;

import net.exoego.keycloak.fuhito.domain.AssignmentId;
import net.exoego.keycloak.fuhito.domain.GradeCode;
import net.exoego.keycloak.fuhito.domain.JobTitleCode;

/**
 * A request to promote a person on a date. It is not checked yet.
 *
 * @param validFrom the first date of the new grade and the new job title
 * @param grade the code of the new grade, or null to keep the grade
 * @param jobTitle the code of the new job title, or null to keep the job title
 * @param assignmentId the ID of the assignment that gets the job title or the head flag, or null for the primary
 *        assignment. Only a request with a job title or a head flag may name one.
 * @param head true or false to set whether the person leads the org unit, or null to keep it
 */
public record PromotionRequest(LocalDate validFrom, GradeCode grade, JobTitleCode jobTitle, AssignmentId assignmentId,
        Boolean head) {
}
