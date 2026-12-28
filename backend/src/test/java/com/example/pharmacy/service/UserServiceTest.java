package com.example.pharmacy.service;

import com.example.pharmacy.entity.Role;
import com.example.pharmacy.entity.User;
import com.example.pharmacy.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock private UserRepository repo;
    @Mock private PasswordEncoder encoder;
    @InjectMocks private UserService service;

    private User existing() {
        User u = new User();
        u.setId(1L);
        u.setUsername("bob");
        u.setEmail("bob@example.com");
        u.setPassword("old-hash");
        u.setRole(Role.values()[0]);
        return u;
    }

    @Test
    void createStoresTheEncodedPasswordNeverThePlainOne() {
        when(encoder.encode("s3cret")).thenReturn("hashed");
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        User u = service.create("bob", "bob@example.com", "s3cret", Role.values()[0]);

        assertEquals("hashed", u.getPassword());
        assertEquals("bob", u.getUsername());
        assertEquals("bob@example.com", u.getEmail());
    }

    @Test
    void updateChangesOnlyNonBlankFields() {
        User u = existing();
        when(repo.findById(1L)).thenReturn(Optional.of(u));
        when(repo.save(u)).thenReturn(u);

        service.update(1L, "  ", "new@example.com", "", null);

        assertEquals("bob", u.getUsername());
        assertEquals("new@example.com", u.getEmail());
        assertEquals("old-hash", u.getPassword());
        verify(encoder, never()).encode(anyString());
    }

    @Test
    void updateReEncodesANewPasswordAndChangesRole() {
        User u = existing();
        Role other = Role.values()[Role.values().length - 1];
        when(repo.findById(1L)).thenReturn(Optional.of(u));
        when(repo.save(u)).thenReturn(u);
        when(encoder.encode("n3w")).thenReturn("new-hash");

        service.update(1L, "robert", null, "n3w", other);

        assertEquals("robert", u.getUsername());
        assertEquals("new-hash", u.getPassword());
        assertEquals(other, u.getRole());
    }

    @Test
    void updateOfUnknownUserFails() {
        when(repo.findById(9L)).thenReturn(Optional.empty());
        assertThrows(NoSuchElementException.class, () -> service.update(9L, "x", null, null, null));
        verify(repo, never()).save(any());
    }

    @Test
    void readAndDeleteDelegateToTheRepository() {
        when(repo.findAll()).thenReturn(List.of(existing()));
        when(repo.findById(1L)).thenReturn(Optional.of(existing()));

        assertEquals(1, service.all().size());
        assertTrue(service.find(1L).isPresent());
        service.delete(1L);
        verify(repo).deleteById(1L);
    }

    @Test
    void createKeepsTheRequestedRoleAndUpdateReturnsTheSavedUser() {
        when(encoder.encode(anyString())).thenReturn("h");
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        for (Role role : Role.values()) {
            assertEquals(role, service.create("u", "u@example.com", "p", role).getRole());
        }

        User u = existing();
        User saved = existing();
        when(repo.findById(1L)).thenReturn(Optional.of(u));
        when(repo.save(u)).thenReturn(saved);
        assertSame(saved, service.update(1L, null, null, null, null));
    }
}
