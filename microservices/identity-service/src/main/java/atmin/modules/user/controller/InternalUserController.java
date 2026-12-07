package atmin.modules.user.controller;

import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/internal/users")
@RequiredArgsConstructor
public class InternalUserController {

    private final UserInternalApi userInternalApi;

    @GetMapping("/{id}")
    public UserDto getUserById(@PathVariable String id) {
        return userInternalApi.getUserById(id);
    }

    @GetMapping("/email/{email}")
    public UserDto getUserByEmail(@PathVariable String email) {
        return userInternalApi.getUserByEmail(email);
    }

    @GetMapping({"", "/all"})
    public List<UserDto> getAllUsers() {
        return userInternalApi.getAllUsers();
    }

    @PostMapping("/batch")
    public List<UserDto> getUsersByIds(@RequestBody List<String> ids) {
        return userInternalApi.getUsersByIds(ids);
    }

    @PostMapping("/contact")
    public void updateUserContactInfo(@RequestParam("email") String email,
                                      @RequestParam(value = "phoneNumber", required = false) String phoneNumber,
                                      @RequestParam(value = "address", required = false) String address) {
        userInternalApi.updateUserContactInfo(email, phoneNumber, address);
    }

    @PostMapping("/presence")
    public void updateUserPresence(@RequestParam("userId") String userId,
                                   @RequestParam("isOnline") boolean isOnline,
                                   @RequestParam("lastSeenAt") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime lastSeenAt) {
        userInternalApi.updateUserPresence(userId, isOnline, lastSeenAt);
    }
}
