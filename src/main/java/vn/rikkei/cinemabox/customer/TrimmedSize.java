package vn.rikkei.cinemabox.customer;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Kiểm tra độ dài chuỗi sau khi cắt khoảng trắng đầu cuối (bỏ qua giá trị null/blank để @NotBlank xử lý riêng). */
@Documented
@Constraint(validatedBy = TrimmedSize.Validator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface TrimmedSize {

    String message() default "Độ dài không hợp lệ";

    int min() default 0;

    int max() default Integer.MAX_VALUE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<TrimmedSize, String> {

        private int min;
        private int max;

        @Override
        public void initialize(TrimmedSize annotation) {
            this.min = annotation.min();
            this.max = annotation.max();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.trim().isEmpty()) {
                return true;
            }
            int length = value.trim().length();
            return length >= min && length <= max;
        }
    }
}
