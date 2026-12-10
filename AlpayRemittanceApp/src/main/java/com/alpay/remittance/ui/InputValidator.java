package com.alpay.remittance.ui;

/**
 * Shared input checks for the forms. The length limits match the column sizes in schema.sql,
 * so text the database would reject is caught with a clear message before anything is saved.
 */
public final class InputValidator {

    public static final int NAME_MAX = 100;     // full_name, bank_name
    public static final int EMAIL_MAX = 100;    // persons.email
    public static final int COUNTRY_MAX = 50;   // persons.country
    public static final int NOTE_MAX = 500;     // work request notes, message, question, response

    public static final String PHONE_HINT =
            "Enter a phone number of 9 to 15 digits, optionally starting with +, for example +233244000111.";

    private InputValidator() {
    }

    /** Digits only, 9 to 15 of them, with an optional leading +. */
    public static boolean isValidPhone(String phone) {
        return phone != null && phone.matches("\\+?\\d{9,15}");
    }

    public static String tooLong(String field, int max) {
        return field + " can be at most " + max + " characters.";
    }
}