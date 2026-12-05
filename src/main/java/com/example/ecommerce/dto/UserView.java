package com.example.ecommerce.dto;

import com.example.ecommerce.entity.User;

public class UserView {
    private Long id;
    private String username;
    private String email;
    private String phone;
    private String address;
    private Integer role;

    public static UserView from(User user) {
        UserView view = new UserView();
        view.id = user.getId();
        view.username = user.getUsername();
        view.email = user.getEmail();
        view.phone = user.getPhone();
        view.address = user.getAddress();
        view.role = user.getRole();
        return view;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getAddress() { return address; }
    public Integer getRole() { return role; }
}
