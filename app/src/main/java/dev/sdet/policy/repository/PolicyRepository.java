package dev.sdet.policy.repository;

import dev.sdet.policy.error.ConcurrentUpdateException;
import dev.sdet.policy.error.DuplicatePolicyException;
import dev.sdet.policy.model.Policy;
import java.util.List;
import java.util.Optional;

/** Puerto de persistencia: el service no conoce DynamoDB, así se prueba sin AWS. */
public interface PolicyRepository {

    /** @throws DuplicatePolicyException si ya existe otra póliza con la misma clave de negocio */
    void create(Policy policy);

    /**
     * Reemplaza {@code previous} por {@code updated} solo si nadie la modificó entretanto.
     *
     * @throws ConcurrentUpdateException si {@code previous} ya no es la versión guardada
     * @throws DuplicatePolicyException si la nueva clave de negocio choca con otra póliza
     */
    void update(Policy previous, Policy updated);

    Optional<Policy> findById(String policyId);

    /** Todas las pólizas, recorriendo todas las páginas del almacenamiento. */
    List<Policy> findAll();

    boolean deleteById(String policyId);
}
