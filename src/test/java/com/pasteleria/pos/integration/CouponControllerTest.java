package com.pasteleria.pos.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pasteleria.pos.domain.entity.Company;
import com.pasteleria.pos.domain.entity.User;
import com.pasteleria.pos.domain.enums.UserRole;
import com.pasteleria.pos.repository.CompanyRepository;
import com.pasteleria.pos.repository.UserRepository;
import com.pasteleria.pos.security.JwtService;
import com.pasteleria.pos.security.UserPrincipal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Productos > Cupones: alta/edición (admin) y validación para canjear (vendedor). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CouponControllerTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private String adminToken;
    private String sellerToken;

    @BeforeEach
    void setUp() {
        Company company = new Company();
        company.setId(UUID.randomUUID());
        company.setName("Centro");
        company.setActive(true);
        company = companyRepository.save(company);
        adminToken = token(user("admin-cupones", UserRole.ADMIN, company));
        sellerToken = token(user("vendedora-cupones", UserRole.SELLER, company));
    }

    @Test
    void adminCreatesAndEditsSellerValidates() throws Exception {
        String body = mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(" promo15 ", TODAY.minusDays(1), TODAY.plusDays(5), 10, "15")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PROMO15"))
                .andExpect(jsonPath("$.status").value("VIGENTE"))
                .andReturn().getResponse().getContentAsString();
        JsonNode created = objectMapper.readTree(body);

        mockMvc.perform(get("/api/coupons/validate").param("code", "Promo15").header("Authorization", sellerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discountPercent").value(15.0));

        mockMvc.perform(put("/api/coupons/" + created.get("id").asText()).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("PROMO20", TODAY.plusDays(2), TODAY.plusDays(9), 3, "20")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PROMO20"))
                .andExpect(jsonPath("$.status").value("PROGRAMADO"));

        mockMvc.perform(get("/api/coupons/validate").param("code", "PROMO20").header("Authorization", sellerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("todavía no está vigente")));

        mockMvc.perform(get("/api/coupons").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("PROMO20"));
    }

    @Test
    void sellerCannotManageCoupons() throws Exception {
        mockMvc.perform(post("/api/coupons").header("Authorization", sellerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("PROMO", TODAY, TODAY, 1, "10")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/coupons").header("Authorization", sellerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void validationErrors() throws Exception {
        // fecha final anterior a la inicial
        mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("PROMO", TODAY, TODAY.minusDays(1), 1, "10")))
                .andExpect(status().isBadRequest());
        // 100% no se permite
        mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("PROMO", TODAY, TODAY, 1, "100")))
                .andExpect(status().isBadRequest());
        // código duplicado
        mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("DUPLI", TODAY, TODAY, 1, "10")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("dupli", TODAY, TODAY, 1, "10")))
                .andExpect(status().isConflict());
        // vencido
        mockMvc.perform(post("/api/coupons").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("VIEJO", TODAY.minusDays(10), TODAY.minusDays(1), 1, "10")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VENCIDO"));
        mockMvc.perform(get("/api/coupons/validate").param("code", "VIEJO").header("Authorization", sellerToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/coupons/validate").param("code", "NOEXISTE").header("Authorization", sellerToken))
                .andExpect(status().isNotFound());
    }

    private User user(String username, UserRole role, Company company) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setName(username);
        u.setUsername(username);
        u.setPasswordHash("pwd");
        u.setRole(role);
        u.setActive(true);
        u.setCompany(company);
        return userRepository.save(u);
    }

    private String token(User u) {
        return "Bearer " + jwtService.generateToken(new UserPrincipal(u));
    }

    private static String json(String code, LocalDate start, LocalDate end, int limit, String percent) {
        return """
                {"code":"%s","startDate":"%s","endDate":"%s","usageLimit":%d,"discountPercent":%s,"active":true}
                """.formatted(code, start, end, limit, percent);
    }
}
