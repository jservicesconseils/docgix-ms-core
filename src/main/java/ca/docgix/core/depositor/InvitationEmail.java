package ca.docgix.core.depositor;

import ca.docgix.core.caller.Caller;

/**
 * Le courriel d'invitation. Il ne dit ni la référence, ni l'objet, ni le nom du
 * déposant : l'adresse a pu être mal saisie.
 */
record InvitationEmail(String subject, String text) {

    private static final String SUBJECT_FR = "%s invite %s à rejoindre DocGix";
    private static final String TEXT_FR = """
            Bonjour,

            %1$s a reçu à son guichet un document déposé au nom de %2$s.

            %1$s utilise DocGix pour enregistrer et suivre les documents, et vous invite à y inscrire votre organisation :
            %3$s

            Une fois inscrite, votre organisation sera reconnue tout de suite aux guichets qui utilisent DocGix, et vous pourrez y gérer vos propres documents.

            Si ce message ne vous concerne pas, ignorez-le.

            DocGix""";

    private static final String SUBJECT_EN = "%s invites %s to join DocGix";
    private static final String TEXT_EN = """
            Hello,

            The front desk of %1$s received a document deposited on behalf of %2$s.

            %1$s uses DocGix to register and track documents, and invites you to sign up your organization:
            %3$s

            Once signed up, your organization will be recognized right away at the front desks that use DocGix, and you can manage your own documents there.

            If this message does not concern you, ignore it.

            DocGix""";

    static InvitationEmail from(Caller agent, String organization, String link) {
        boolean english = "en".equals(agent.language());
        return new InvitationEmail(
                (english ? SUBJECT_EN : SUBJECT_FR).formatted(agent.organizationName(), organization),
                (english ? TEXT_EN : TEXT_FR).formatted(agent.organizationName(), organization, link));
    }
}
