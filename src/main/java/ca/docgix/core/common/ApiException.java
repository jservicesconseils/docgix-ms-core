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

    public static ApiException futureReception() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FUTURE_RECEPTION",
                "La date de réception est dans le futur");
    }

    public static ApiException pastDueDate() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PAST_DUE_DATE", "L'échéance est déjà passée");
    }

    public static ApiException reasonRequired() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "REASON_REQUIRED",
                "Un motif est obligatoire pour corriger un classement");
    }

    public static ApiException notClassified() {
        return new ApiException(HttpStatus.CONFLICT, "NOT_CLASSIFIED", "Le courrier doit d'abord être classé");
    }

    public static ApiException alreadyForwarded() {
        return new ApiException(HttpStatus.CONFLICT, "ALREADY_FORWARDED",
                "Le courrier est déjà transmis : il faut le transmettre à nouveau pour changer de service");
    }

    public static ApiException isDuplicate() {
        return new ApiException(HttpStatus.CONFLICT, "IS_DUPLICATE", "Ce courrier est rapproché d'un autre");
    }

    public static ApiException invalidDuplicate() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_DUPLICATE",
                "Aucun autre courrier d'origine n'a cette référence");
    }

    public static ApiException unreadableFile() {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "UNREADABLE_FILE",
                "Seuls un PDF sans mot de passe ou des images JPEG sont acceptés");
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
