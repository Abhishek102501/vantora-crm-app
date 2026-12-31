package com.mtcrm.lead;

import com.mtcrm.activity.ActivityService;
import com.mtcrm.common.api.CsvImport;
import com.mtcrm.common.api.PageResponse;
import com.mtcrm.common.api.PageableFactory;
import com.mtcrm.common.exception.BadRequestException;
import com.mtcrm.common.exception.NotFoundException;
import com.mtcrm.tenant.TenantContext;
import com.mtcrm.tenant.TenantQuotaService;
import com.mtcrm.user.UserRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.UUID;

@Service
public class LeadService {
    private static final Set<String> SORTS = Set.of("firstName", "lastName", "company", "stage", "estimatedValue", "createdAt", "updatedAt");
    private final LeadRepository leads;
    private final UserRepository users;
    private final ActivityService activities;
    private final TenantQuotaService quotas;

    public LeadService(LeadRepository leads, UserRepository users, ActivityService activities, TenantQuotaService quotas) {
        this.leads = leads;
        this.users = users;
        this.activities = activities;
        this.quotas = quotas;
    }

    @Transactional(readOnly = true)
    public PageResponse<LeadDtos.Response> list(String query, LeadStage stage, int page, int size, String sort, String direction) {
        var result = leads.search(TenantContext.require(), query == null ? "" : query.trim(), stage,
                PageableFactory.create(page, size, sort, direction, SORTS));
        return PageResponse.from(result, LeadDtos.Response::from);
    }

    @Transactional(readOnly = true)
    public LeadDtos.Response get(UUID id) { return LeadDtos.Response.from(find(id)); }

    @Transactional
    @CacheEvict(cacheNames = "dashboard", key = "T(com.mtcrm.tenant.TenantContext).require().toString()")
    public LeadDtos.Response create(LeadDtos.Request request) {
        quotas.assertCanCreate(TenantQuotaService.Resource.LEAD);
        validateOwner(request.ownerId());
        Lead lead = new Lead();
        lead.setTenantId(TenantContext.require());
        apply(lead, request);
        leads.save(lead);
        activities.record("CREATED", "LEAD", lead.getId(), "Created lead " + lead.getFirstName() + " " + lead.getLastName());
        return LeadDtos.Response.from(lead);
    }

    @Transactional
    @CacheEvict(cacheNames = "dashboard", key = "T(com.mtcrm.tenant.TenantContext).require().toString()")
    public LeadDtos.Response update(UUID id, LeadDtos.Request request) {
        validateOwner(request.ownerId());
        Lead lead = find(id);
        apply(lead, request);
        activities.record("UPDATED", "LEAD", id, "Updated lead " + lead.getFirstName() + " " + lead.getLastName());
        return LeadDtos.Response.from(lead);
    }

    @Transactional
    @CacheEvict(cacheNames = "dashboard", key = "T(com.mtcrm.tenant.TenantContext).require().toString()")
    public LeadDtos.Response changeStage(UUID id, LeadStage stage) {
        Lead lead = find(id);
        LeadStage old = lead.getStage();
        lead.setStage(stage);
        lead.setStageChangedAt(Instant.now());
        activities.record("STAGE_CHANGED", "LEAD", id, "Moved lead from " + old + " to " + stage);
        return LeadDtos.Response.from(lead);
    }

    @Transactional
    @CacheEvict(cacheNames = "dashboard", key = "T(com.mtcrm.tenant.TenantContext).require().toString()")
    public void delete(UUID id) {
        Lead lead = find(id);
        leads.delete(lead);
        activities.record("DELETED", "LEAD", id, "Deleted lead " + lead.getFirstName() + " " + lead.getLastName());
    }

    /** Imports leads into the authenticated tenant only; ownerId in the file is ignored. */
    @Transactional
    @CacheEvict(cacheNames = "dashboard", key = "T(com.mtcrm.tenant.TenantContext).require().toString()")
    public CsvImport.Result importCsv(org.springframework.web.multipart.MultipartFile file) {
        List<CsvImport.Row> rows = CsvImport.read(file);
        List<String> errors = new ArrayList<>();
        int imported = 0;
        Pattern email = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
        for (CsvImport.Row row : rows) {
            try {
                String first = row.get("firstName", "first_name");
                String last = row.get("lastName", "last_name");
                if (first == null || last == null) {
                    String name = row.get("name");
                    if (name != null && name.contains(" ")) {
                        first = name.substring(0, name.indexOf(' '));
                        last = name.substring(name.indexOf(' ') + 1).trim();
                    }
                }
                if (first == null || last == null || last.isBlank())
                    throw new IllegalArgumentException("firstName and lastName are required");
                String mail = row.get("email");
                if (mail != null && (mail.length() > 254 || !email.matcher(mail).matches()))
                    throw new IllegalArgumentException("email is invalid");
                String stageText = row.get("stage");
                LeadStage stage = stageText == null ? LeadStage.NEW
                        : LeadStage.valueOf(stageText.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
                String valueText = row.get("estimatedValue", "estimated_value", "value");
                BigDecimal value = valueText == null ? BigDecimal.ZERO
                        : new BigDecimal(valueText.replace(",", "").replace("₹", "").trim());
                if (value.signum() < 0) throw new IllegalArgumentException("estimatedValue must not be negative");
                quotas.assertCanCreate(TenantQuotaService.Resource.LEAD);
                Lead lead = new Lead();
                lead.setTenantId(TenantContext.require());
                apply(lead, new LeadDtos.Request(limit(first, 80), limit(last, 80), mail,
                        limit(row.get("phone"), 40), limit(row.get("company"), 160),
                        limit(row.get("title"), 120), limit(row.get("source"), 80), stage, value, null,
                        limit(row.get("notes"), 5000)));
                leads.save(lead);
                imported++;
            } catch (RuntimeException ex) {
                errors.add("Line " + row.line() + ": " + ex.getMessage());
            }
        }
        if (imported > 0) activities.record("IMPORTED", "LEAD", null, "Imported " + imported + " leads from CSV");
        return new CsvImport.Result(imported, errors.size(), errors);
    }

    private static String limit(String value, int max) {
        if (value == null) return null;
        if (value.length() > max) throw new IllegalArgumentException("value exceeds " + max + " characters");
        return value;
    }

    private Lead find(UUID id) {
        return leads.findByIdAndTenantId(id, TenantContext.require()).orElseThrow(() -> new NotFoundException("Lead not found"));
    }

    private void validateOwner(UUID id) {
        if (id != null && users.findByIdAndTenantId(id, TenantContext.require()).isEmpty())
            throw new BadRequestException("Owner must be a user in your company");
    }

    private static void apply(Lead l, LeadDtos.Request r) {
        l.setFirstName(r.firstName().trim()); l.setLastName(r.lastName().trim());
        l.setEmail(blank(r.email())); l.setPhone(blank(r.phone())); l.setCompany(blank(r.company()));
        l.setTitle(blank(r.title())); l.setSource(blank(r.source()));
        if (l.getStage() != r.stage()) l.setStageChangedAt(Instant.now());
        l.setStage(r.stage());
        l.setEstimatedValue(r.estimatedValue() == null ? BigDecimal.ZERO : r.estimatedValue());
        l.setOwnerId(r.ownerId()); l.setNotes(blank(r.notes()));
    }
    private static String blank(String v) { return v == null || v.isBlank() ? null : v.trim(); }
}
