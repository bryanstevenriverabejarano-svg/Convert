package salve.core.memory;

import salve.core.mind.Episode;
import salve.core.mind.FamilyFacts;
import salve.core.mind.Interlocutor;
import salve.core.text.FastText;
import salve.data.db.RecuerdoEntity;

/** The graph/session never treats a historical candidate as an authenticated profile.
 * Existing rows are not changed, upgraded or deleted by this view. */
public final class OwnerProfileEvidence {
    private OwnerProfileEvidence() {}

    public static Interlocutor.Known interlocutor(RecuerdoEntity name, RecuerdoEntity relation) {
        String declaredName = trusted(name, "profile:name")
                ? Interlocutor.directNameDeclaration(name.frase) : null;
        boolean creator = (trusted(relation, "profile:relation") && Interlocutor.declaresCreator(relation.frase))
                || (declaredName != null && Interlocutor.declaresCreator(name.frase));
        return new Interlocutor.Known(declaredName,
                declaredName == null ? null : Episode.memoryId(name.id), creator,
                declaredName == null ? null : name.frase);
    }

    /** Family graph edges also need canonical owner declarations, not old candidate text. */
    public static boolean trustedFamily(RecuerdoEntity row) {
        if (row == null || !MemoryProvenance.isVerifiedOwnerDeclaration(row)
                || MemoryWritePolicy.nonFactualNarrative(row.frase)) return false;
        for (FamilyFacts.Member member : FamilyFacts.parse(row.frase))
            if (MemoryProvenance.hasTag(row, "profile:" + member.category())
                    && FastText.foldWords(member.statement()).equals(FastText.foldWords(row.frase))) return true;
        return false;
    }

    private static boolean trusted(RecuerdoEntity row, String tag) {
        return row != null && MemoryProvenance.hasTag(row, tag)
                && MemoryProvenance.isVerifiedOwnerDeclaration(row)
                && !MemoryWritePolicy.nonFactualNarrative(row.frase);
    }
}
