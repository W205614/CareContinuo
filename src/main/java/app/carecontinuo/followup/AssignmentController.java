package app.carecontinuo.followup;

import app.carecontinuo.identity.Accounts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
class AssignmentController {
    private final Accounts accounts;
    private final Followups followups;

    AssignmentController(Accounts accounts, Followups followups) {
        this.accounts = accounts;
        this.followups = followups;
    }

    @GetMapping("/assignments")
    Followups.AssignmentPage assignments(Principal principal, @RequestParam @Positive long departmentId,
                                         @RequestParam(required = false) @Positive Long afterId) {
        return followups.unassigned(accounts.actor(principal), departmentId, afterId);
    }

    @PostMapping("/followups/{id}/reassign")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reassign(Principal principal, @PathVariable @Positive long id,
                  @Valid @RequestBody Followups.Reassignment input) {
        followups.reassign(accounts.actor(principal), id, input);
    }
}
