package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/** Review form backing the manual date entry (backlog.md tranche 3; dates are auto-detected from tranche 6). */
@Getter
@Setter
public class ValidateForm {

  @NotNull private LocalDate date;
}
