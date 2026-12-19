package ru.urfu.marketplace.users.verification.checks;

public final class InnChecksum {
    private static final int[] FIRST = {7, 2, 4, 10, 3, 5, 9, 4, 6, 8};
    private static final int[] SECOND = {3, 7, 2, 4, 10, 3, 5, 9, 4, 6, 8};

    private InnChecksum() {}

    public static boolean valid(String inn) {
        return inn.matches("[0-9]{12}") && !inn.equals("000000000000")
                && matchesDigit(inn, FIRST) && matchesDigit(inn, SECOND);
    }

    private static boolean matchesDigit(String inn, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += (inn.charAt(i) - '0') * weights[i];
        }
        return sum % 11 % 10 == inn.charAt(weights.length) - '0';
    }
}
