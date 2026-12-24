package ca.docgix.core.common;

import org.springframework.http.HttpStatus;

/** Erreur métier renvoyée au client. {@code code} est stable : l'interface s'en sert pour choisir le message affiché. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Ce compte n'a pas ce droit");
    }

    public static ApiException mfaRequired() {
        return new ApiException(HttpStatus.FORBIDDEN, "MFA_REQUIRED", "La double authentification doit être activée");
    }

    public static ApiException identityUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "IDENTITY_UNAVAILABLE",
                "Le service des comptes ne répond pas");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Introuvable");
    }

    public static ApiException nameAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "NAME_ALREADY_USED", "Ce nom existe déjà");
    }

    public static ApiException idAlreadyUsed() {
        return new ApiException(HttpStatus.CONFLICT, "ID_ALREADY_USED", "Cet identifiant est déjà pris");
    }

    public static ApiException inactiveChoice() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INACTIVE_CHOICE",
                "Ce service ou ce type de demande n'existe pas ou n'est plus proposé");
    }

    public static ApiException inUse() {
        return new ApiException(HttpStatus.CONFLICT, "IN_USE",
                "Des documents utilisent ce choix : il peut être retiré, pas supprimé");
    }

    public static ApiException inARoute() {
        return new ApiException(HttpStatus.CONFLICT, "IN_A_ROUTE", "Le circuit d'un type passe par ce service");
    }

    public static ApiException lastChoice() {
        return new ApiException(HttpStatus.CONFLICT, "LAST_CHOICE", "Cette liste doit garder au moins un choix");
    }

    public static ApiException notAMember() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NOT_A_MEMBER",
                "Cette personne n'est pas, ou plus, dans ce service");
    }

    public static ApiException draftExpired() {
        return new ApiException(HttpStatus.CONFLICT, "DRAFT_EXPIRED", "Ce document numérisé n'est plus disponible");
    }

    public static ApiException futureReception() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FUTURE_RECEPTION",
                "La date de réception est dans le futur");
    }

    public static ApiException pastDueDate() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PAST_DUE_DATE", "L'échéance est déjà passée");
    }

    public static ApiException invalidPeriod() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PERIOD",
                "La période doit finir après son début, et durer trois ans au plus");
    }

    public static ApiException reasonRequired() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "REASON_REQUIRED",
                "Un motif est obligatoire pour corriger un classement ou sortir du circuit");
    }

    public static ApiException notClassified() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_CLASSIFIED", "Le document doit d'abord être classé");
    }

    public static ApiException notForwarded() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_FORWARDED", "Le document n'est pas encore dans un service");
    }

    public static ApiException followsARoute() {
        return new ApiException(HttpStatus.CONFLICT, "FOLLOWS_A_ROUTE",
                "Le document suit un circuit : seul un agent du guichet peut l'en faire sortir");
    }

    public static ApiException routeTooLong() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "ROUTE_TOO_LONG",
                "Les étapes durent plus d'un an en tout");
    }

    public static ApiException alreadyForwarded() {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_FORWARDED",
                "Le document est déjà transmis : il faut le transmettre à nouveau pour changer de service");
    }

    public static ApiException isDuplicate() {
        return new ApiException(HttpStatus.CONFLICT, "IS_DUPLICATE", "Ce document est rapproché d'un autre");
    }

    public static ApiException invalidDuplicate() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_DUPLICATE",
                "Aucun autre document d'origine n'a cette référence");
    }

    public static ApiException unreadableFile() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "UNREADABLE_FILE",
                "Seuls un PDF sans mot de passe ou des images JPEG sont acceptés");
    }

    public static ApiException signatureRequired() {
        return new ApiException(HttpStatus.CONFLICT, "SIGNATURE_REQUIRED",
                "Cette étape se termine par une signature ou un refus");
    }

    public static ApiException notToSign() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_TO_SIGN", "Aucune signature n'est demandée sur ce document");
    }

    public static ApiException nothingToSign() {
        return new ApiException(HttpStatus.CONFLICT, "NOTHING_TO_SIGN", "Le document n'a pas de copie numérisée");
    }

    public static ApiException documentChanged() {
        return new ApiException(HttpStatus.CONFLICT, "DOCUMENT_CHANGED",
                "Le document a une nouvelle version : il faut la lire avant de signer");
    }

    public static ApiException invalidSignature() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_SIGNATURE", "Le tracé est illisible");
    }

    public static ApiException codeTooSoon() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CODE_TOO_SOON",
                "Un code vient d'être envoyé : attendre avant d'en demander un autre");
    }

    public static ApiException codeExpired() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CODE_EXPIRED",
                "Ce code n'est plus valable : il faut en demander un autre");
    }

    public static ApiException wrongCode() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WRONG_CODE", "Ce code n'est pas le bon");
    }

    public static ApiException notInvitable() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_INVITABLE",
                "Ce document ne vient pas d'une organisation à inviter");
    }

    public static ApiException alreadyInvited() {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_INVITED",
                "Une invitation est déjà partie à cette adresse il y a moins de sept jours");
    }

    public static ApiException tooManyInvitations() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_INVITATIONS",
                "Trop d'invitations envoyées aujourd'hui");
    }

    public static ApiException emailUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_UNAVAILABLE", "Le courriel n'a pas pu partir");
    }

    public static ApiException signedDocument() {
        return new ApiException(HttpStatus.CONFLICT, "SIGNED_DOCUMENT",
                "Le document est signé et traité : sa copie ne se remplace plus");
    }

    public static ApiException fileTooLarge() {
        return new ApiException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "Le fichier est trop lourd");
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
