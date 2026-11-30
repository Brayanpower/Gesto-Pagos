package com.proyecto.servicios.repositorys.catalogos;

import com.proyecto.servicios.entity.catalogos.CatalogoColonia;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogoColoniaRepository extends JpaRepository<CatalogoColonia, Long> {

    List<CatalogoColonia> findByCatalogoMunicipioId(Long municipioId);

    Optional<CatalogoColonia> findFirstByColoniaIgnoreCaseAndCatalogoMunicipioId(String colonia, Long municipioId);

    List<CatalogoColonia> findByColoniaContainingIgnoreCaseOrderByColoniaAsc(String colonia);
}
