package com.proyecto.servicios.repositorys.catalogos;

import com.proyecto.servicios.entity.catalogos.CatalogoEstado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogoEstadoRepository extends JpaRepository<CatalogoEstado, Long> {

    List<CatalogoEstado> findByCatalogoPaisId(Long paisId);

    Optional<CatalogoEstado> findFirstByEstadoIgnoreCaseAndCatalogoPaisId(String estado, Long paisId);

    List<CatalogoEstado> findByEstadoContainingIgnoreCaseOrderByEstadoAsc(String estado);
}
