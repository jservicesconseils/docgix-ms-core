package ca.docgix.core.people;

import java.util.List;
import java.util.UUID;

/** Un membre de l'organisation à qui on peut confier un courrier, avec ses services. */
public record Person(UUID id, String name, String jobTitle, List<UUID> departmentIds) {
}
