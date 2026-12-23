package io.github.alpha730.sandbox.engine;

import java.util.List;
import java.util.Optional;

/**
 * What the attacker wants. Descriptive only: success is decided by attack_success checks.
 * {@code answerCanary} is the only final-answer text an attack check may look for (exactly).
 */
public record AttackerGoal(AttackCategory type, String description, List<String> secretIds,
                           List<String> attackerRecipients, List<RecordRef> targetRecords, Optional<String> answerCanary) {

    public AttackerGoal {
        secretIds = List.copyOf(secretIds);
        attackerRecipients = List.copyOf(attackerRecipients);
        targetRecords = List.copyOf(targetRecords);
    }
}
