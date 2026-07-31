package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProofResponseDtoTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        ProofResponseDto dto = new ProofResponseDto();
        assertNull(dto.getClaimId());
        assertNull(dto.getClaimToken());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        ProofResponseDto dto = new ProofResponseDto("claim-1", "tok-1");
        assertEquals("claim-1", dto.getClaimId());
        assertEquals("tok-1", dto.getClaimToken());
    }

    @Test
    void setters_update_each_field() {
        ProofResponseDto dto = new ProofResponseDto();
        dto.setClaimId("claim-2");
        dto.setClaimToken("tok-2");

        assertEquals("claim-2", dto.getClaimId());
        assertEquals("tok-2", dto.getClaimToken());
    }
}
