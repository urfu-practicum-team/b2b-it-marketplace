package ru.urfu.marketplace.users.profiles.service;

public class InvalidSkills extends RuntimeException {
    public InvalidSkills(String message) {
        super(message);
    }
}
