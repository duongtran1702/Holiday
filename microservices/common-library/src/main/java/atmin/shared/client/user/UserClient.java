package atmin.shared.client.user;

import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDateTime;
import java.util.List;

@FeignClient(
        name = "identity-service",
        url = "${app.services.identity-url:http://localhost:8081}",
        path = "/api/v1/internal/users",
        fallback = UserClientFallback.class
)
public interface UserClient extends UserInternalApi {

    @Override
    @GetMapping("/{id}")
    UserDto getUserById(@PathVariable("id") String id);

    @Override
    @GetMapping("/email/{email}")
    UserDto getUserByEmail(@PathVariable("email") String email);

    @Override
    @PostMapping("/batch")
    List<UserDto> getUsersByIds(@RequestBody List<String> ids);

    @Override
    @GetMapping("/all")
    List<UserDto> getAllUsers();

    @Override
    @PostMapping("/contact")
    void updateUserContactInfo(@RequestParam("email") String email,
                               @RequestParam(value = "phoneNumber", required = false) String phoneNumber,
                               @RequestParam(value = "address", required = false) String address);

    @Override
    @PostMapping("/presence")
    void updateUserPresence(@RequestParam("userId") String userId,
                            @RequestParam("isOnline") boolean isOnline,
                            @RequestParam("lastSeenAt") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime lastSeenAt);
}
