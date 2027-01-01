package com.artelier.api.shared.swagger;

/**
 * Reusable JSON examples for Swagger documentation.
 * Kept as constants so controllers stay readable and examples stay in sync.
 *
 * <p>Conventions used across all examples:
 * <ul>
 *   <li>Generic fake data (John Doe, example.com).</li>
 *   <li>Monetary values in COP (Colombian pesos), no decimals needed in practice.</li>
 *   <li>Timestamps in ISO-8601 UTC.</li>
 *   <li>The same order / product / payment ids are reused so examples tell one coherent story.</li>
 * </ul>
 */
public final class SwaggerExamples {

    // =========================================================
    // Shared error examples
    // =========================================================

    public static final String UNAUTHORIZED = """
            {
              "success": false,
              "message": "Unauthorized"
            }
            """;

    public static final String FORBIDDEN = """
            {
              "success": false,
              "message": "Access Denied"
            }
            """;

    public static final String ACCESS_DENIED = """
            {
              "success": false,
              "message": "Access denied to this order"
            }
            """;

    public static final String NOT_FOUND = """
            {
              "success": false,
              "message": "Resource not found"
            }
            """;

    public static final String INVALID_UUID = """
            {
              "success": false,
              "message": "Invalid value for parameter 'id'"
            }
            """;

    public static final String VALIDATION_FAILED = """
            {
              "success": false,
              "message": "Validation failed",
              "data": [
                {
                  "field": "items",
                  "message": "must not be empty"
                }
              ]
            }
            """;

    public static final String SERVER_ERROR = """
            {
              "success": false,
              "message": "Something went wrong"
            }
            """;

    // =========================================================
    // Pagination and upload validation errors
    // =========================================================

    public static final String PAGINATION_NEGATIVE_PAGE = """
            {
              "success": false,
              "message": "Page index cannot be negative"
            }
            """;

    public static final String PAGINATION_INVALID_SIZE = """
            {
              "success": false,
              "message": "Page size must be between 1 and 100"
            }
            """;

    public static final String UPLOAD_EMPTY_FILE = """
            {
              "success": false,
              "message": "Image file cannot be empty"
            }
            """;

    public static final String UPLOAD_TOO_LARGE = """
            {
              "success": false,
              "message": "Each image must not exceed 5 MB"
            }
            """;

    public static final String UPLOAD_INVALID_MEDIA_TYPE = """
            {
              "success": false,
              "message": "Only image files are allowed"
            }
            """;

    // =========================================================
    // Auth examples
    // =========================================================

    public static final String PASSWORD_RECOVERY_REQUESTED = """
            {
              "success": true,
              "message": "Password recovery request processed",
              "data": {
                "message": "If the account exists, a password recovery email will be sent."
              }
            }
            """;

    public static final String PASSWORD_RESET_SUCCESSFUL = """
            {
              "success": true,
              "message": "Password changed successfully",
              "data": {
                "message": "Your password has been changed successfully."
              }
            }
            """;

    public static final String USER_REGISTERED = """
            {
              "success": true,
              "message": "User registered successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440000",
                "username": "johndoe",
                "firstName": "John",
                "lastName": "Doe",
                "phoneCountryCode": "+57",
                "phoneNumber": "3001234567",
                "profileImageUrl": null,
                "status": "PENDING_VERIFICATION",
                "role": "BUYER",
                "emails": [],
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    public static final String AUTH_RESPONSE = """
            {
              "success": true,
              "message": "Login successful",
              "data": {
                "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
                "refreshToken": "opaque-refresh-token",
                "tokenType": "Bearer",
                "expiresIn": 900
              }
            }
            """;

    public static final String LOGGED_OUT = """
            {
              "success": true,
              "message": "Logged out successfully",
              "data": null
            }
            """;

    // =========================================================
    // User examples
    // =========================================================

    public static final String USER_PROFILE = """
            {
              "success": true,
              "message": "User profile retrieved successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440000",
                "username": "johndoe",
                "firstName": "John",
                "lastName": "Doe",
                "phoneCountryCode": "+57",
                "phoneNumber": "3001234567",
                "profileImageUrl": "https://res.cloudinary.com/example/image/upload/profile.jpg",
                "status": "ACTIVE",
                "role": "BUYER",
                "emails": [],
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    // =========================================================
    // User email examples
    // =========================================================

    public static final String USER_EMAIL_ADDED = """
            {
              "success": true,
              "message": "Email added successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440010",
                "email": "john.doe@example.com",
                "isPrimary": false,
                "isVerified": false,
                "verifiedAt": null,
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    public static final String USER_EMAIL_VERIFIED = """
            {
              "success": true,
              "message": "Email verified successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440010",
                "email": "john.doe@example.com",
                "isPrimary": true,
                "isVerified": true,
                "verifiedAt": "2026-11-05T18:30:00Z",
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    public static final String USER_EMAIL_RESEND_QUEUED = """
            {
              "success": true,
              "message": "Verification email queued",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440010",
                "email": "john.doe@example.com",
                "isPrimary": false,
                "isVerified": false,
                "verifiedAt": null,
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    public static final String USER_EMAIL_PRIMARY_UPDATED = """
            {
              "success": true,
              "message": "Primary email updated successfully",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440010",
                "email": "john.doe@example.com",
                "isPrimary": true,
                "isVerified": true,
                "verifiedAt": "2026-11-05T18:30:00Z",
                "createdAt": "2026-11-05T18:00:00Z"
              }
            }
            """;

    // =========================================================
    // Order examples
    // =========================================================

    public static final String ORDER_REQUEST = """
            {
              "items": [
                {
                  "productId": "550e8400-e29b-41d4-a716-446655440100",
                  "quantity": 2,
                  "customNotes": "Gift wrap this one"
                },
                {
                  "productId": "660e8400-e29b-41d4-a716-446655440101",
                  "quantity": 1
                }
              ],
              "shippingAddress": "Cra 15 #93-47, Bogotá, Colombia",
              "notes": "Please deliver after 5 PM"
            }
            """;

    public static final String ORDER_CREATED = """
            {
              "success": true,
              "message": "Order created successfully",
              "data": {
                "id": "770e8400-e29b-41d4-a716-446655440002",
                "status": "PENDING_PAYMENT",
                "subtotal": 128000.00,
                "total": 128000.00,
                "shippingAddress": "Cra 15 #93-47, Bogotá, Colombia",
                "notes": "Please deliver after 5 PM",
                "createdAt": "2026-11-05T18:00:00Z",
                "items": [
                  {
                    "productId": "550e8400-e29b-41d4-a716-446655440100",
                    "productName": "Handmade Ceramic Mug",
                    "quantity": 2,
                    "unitPrice": 45000.00,
                    "customNotes": "Gift wrap this one"
                  },
                  {
                    "productId": "660e8400-e29b-41d4-a716-446655440101",
                    "productName": "Handmade Ceramic Bowl",
                    "quantity": 1,
                    "unitPrice": 38000.00
                  }
                ]
              }
            }
            """;

    public static final String ORDER_LIST = """
            {
              "success": true,
              "message": "Orders fetched",
              "data": [
                {
                  "id": "770e8400-e29b-41d4-a716-446655440002",
                  "status": "PAID",
                  "subtotal": 128000.00,
                  "total": 128000.00,
                  "shippingAddress": "Cra 15 #93-47, Bogotá, Colombia",
                  "createdAt": "2026-11-05T18:00:00Z",
                  "items": []
                }
              ]
            }
            """;

    public static final String ORDER_PAGE = """
            {
              "success": true,
              "message": "Orders fetched",
              "data": {
                "content": [],
                "totalElements": 42,
                "totalPages": 5,
                "first": true,
                "last": false,
                "numberOfElements": 10,
                "empty": false
              }
            }
            """;

    public static final String ORDER_DETAIL = """
            {
              "success": true,
              "message": "Order fetched",
              "data": {
                "id": "770e8400-e29b-41d4-a716-446655440002",
                "status": "PAID",
                "subtotal": 128000.00,
                "total": 128000.00,
                "shippingAddress": "Cra 15 #93-47, Bogotá, Colombia",
                "createdAt": "2026-11-05T18:00:00Z",
                "items": []
              }
            }
            """;

    public static final String ORDER_STATUS_UPDATED = """
            {
              "success": true,
              "message": "Order status updated",
              "data": {
                "id": "770e8400-e29b-41d4-a716-446655440002",
                "status": "SHIPPED"
              }
            }
            """;

    public static final String ORDER_NOT_FOUND = """
            {
              "success": false,
              "message": "Order not found"
            }
            """;

    // =========================================================
    // Payment examples
    // =========================================================

    public static final String PAYMENT_CREATED_CARD_OR_NEQUI = """
            {
              "success": true,
              "message": "Payment created successfully",
              "data": {
                "id": "880e8400-e29b-41d4-a716-446655440003",
                "orderId": "770e8400-e29b-41d4-a716-446655440002",
                "reference": "ORDER-770e8400-1793901600000",
                "status": "PENDING",
                "amount": 128000.00
              }
            }
            """;

    public static final String PAYMENT_CREATED_PSE = """
            {
              "success": true,
              "message": "Payment created successfully",
              "data": {
                "id": "880e8400-e29b-41d4-a716-446655440003",
                "orderId": "770e8400-e29b-41d4-a716-446655440002",
                "reference": "ORDER-770e8400-1793901600000",
                "status": "PENDING",
                "amount": 128000.00,
                "redirectUrl": "https://bank.example.com/pse/redirect"
              }
            }
            """;

    public static final String PAYMENT_APPROVED = """
            {
              "success": true,
              "message": "Payment retrieved successfully",
              "data": {
                "id": "880e8400-e29b-41d4-a716-446655440003",
                "orderId": "770e8400-e29b-41d4-a716-446655440002",
                "wompiTransactionId": "1292-1602113476-10985",
                "reference": "ORDER-770e8400-1793901600000",
                "status": "APPROVED",
                "amount": 128000.00,
                "paymentMethod": "NEQUI",
                "paidAt": "2026-11-05T18:10:00Z"
              }
            }
            """;

    public static final String PAYMENT_NOT_FOUND = """
            {
              "success": false,
              "message": "Payment not found for order"
            }
            """;

    public static final String FINANCIAL_INSTITUTIONS = """
            {
              "success": true,
              "message": "Financial institutions retrieved successfully",
              "data": [
                { "financial_institution_code": "1007", "financial_institution_name": "Bancolombia" },
                { "financial_institution_code": "1022", "financial_institution_name": "Banco de Bogotá" }
              ]
            }
            """;

    // =========================================================
    // Admin — users
    // =========================================================

    public static final String USER_BANNED = """
            {
              "success": true,
              "message": "User banned"
            }
            """;

    public static final String USER_UNBANNED = """
            {
              "success": true,
              "message": "User unbanned"
            }
            """;

    public static final String USER_PAGE = """
            {
              "success": true,
              "message": "Users retrieved",
              "data": {
                "content": [
                  {
                    "id": "550e8400-e29b-41d4-a716-446655440000",
                    "email": "john.doe@example.com",
                    "fullName": "John Doe",
                    "phone": "+573001234567",
                    "banned": false,
                    "role": "BUYER"
                  }
                ],
                "totalElements": 1,
                "totalPages": 1,
                "size": 20,
                "number": 0,
                "first": true,
                "last": true,
                "empty": false
              }
            }
            """;

    // =========================================================
    // Banners (public storefront and admin)
    // =========================================================

    public static final String BANNER_LIST = """
            {
              "success": true,
              "message": "Banners retrieved",
              "data": [
                {
                  "id": "990e8400-e29b-41d4-a716-446655440004",
                  "isActive": true,
                  "createdAt": "2026-01-15T10:30:00Z",
                  "items": []
                }
              ]
            }
            """;

    public static final String BANNER_LIST_ACTIVE = """
            {
              "success": true,
              "message": "Banners retrieved",
              "data": [
                {
                  "id": "990e8400-e29b-41d4-a716-446655440004",
                  "isActive": true,
                  "createdAt": "2026-01-15T10:30:00Z",
                  "items": [
                    {
                      "id": "aa0e8400-e29b-41d4-a716-446655440005",
                      "isActive": true,
                      "sortOrder": 1,
                      "title": "Featured artwork",
                      "showTitle": true,
                      "backgroundImageUrl": "https://res.cloudinary.com/example/image/upload/banner.jpg",
                      "backgroundImageCloudinaryId": "artelier/banners/banner",
                      "model3dUrl": null,
                      "model3dPublicId": null,
                      "description": null,
                      "showDescription": false,
                      "buttonLabel": null,
                      "buttonUrl": null,
                      "showButton": false
                    }
                  ]
                }
              ]
            }
            """;

    public static final String BANNER_CREATED = """
            {
              "success": true,
              "message": "Banner created",
              "data": {
                "id": "990e8400-e29b-41d4-a716-446655440004",
                "isActive": true,
                "createdAt": "2026-01-15T10:30:00Z",
                "items": []
              }
            }
            """;

    public static final String BANNER_UPLOADED = """
            {
              "success": true,
              "message": "Asset uploaded",
              "data": {
                "url": "https://res.cloudinary.com/example/image/upload/banner.jpg",
                "publicId": "artelier/banners/banner"
              }
            }
            """;

    public static final String BANNER_NOT_FOUND = """
            {
              "success": false,
              "message": "Banner not found: <uuid>"
            }
            """;

    public static final String STATUS_ACTIVATE = """
            {
              "isActive": true
            }
            """;

    public static final String STATUS_DEACTIVATE = """
            {
              "isActive": false
            }
            """;

    // =========================================================
    // Banner items
    // =========================================================

    public static final String BANNER_ITEM = """
            {
              "success": true,
              "message": "Item added",
              "data": {
                "id": "aa0e8400-e29b-41d4-a716-446655440005",
                "isActive": true,
                "sortOrder": 1,
                "title": "Featured artwork",
                "showTitle": true,
                "backgroundImageUrl": "https://res.cloudinary.com/example/image/upload/banner.jpg",
                "backgroundImageCloudinaryId": "artelier/banners/banner",
                "model3dUrl": null,
                "model3dPublicId": null,
                "description": null,
                "showDescription": false,
                "buttonLabel": null,
                "buttonUrl": null,
                "showButton": false
              }
            }
            """;

    public static final String BANNER_ITEM_CREATED = """
            {
              "success": true,
              "message": "Item created",
              "data": {
                "id": "aa0e8400-e29b-41d4-a716-446655440005",
                "isActive": true,
                "sortOrder": 1,
                "title": "Featured artwork",
                "showTitle": true,
                "backgroundImageUrl": "https://res.cloudinary.com/example/image/upload/banner.jpg",
                "backgroundImageCloudinaryId": "artelier/banners/banner",
                "model3dUrl": null,
                "model3dPublicId": null,
                "description": null,
                "showDescription": false,
                "buttonLabel": null,
                "buttonUrl": null,
                "showButton": false
              }
            }
            """;

    public static final String BANNER_ITEM_UPDATED = """
            {
              "success": true,
              "message": "Item updated",
              "data": {
                "id": "aa0e8400-e29b-41d4-a716-446655440005",
                "isActive": true,
                "sortOrder": 1,
                "title": "Updated artwork",
                "showTitle": true,
                "backgroundImageUrl": "https://res.cloudinary.com/example/image/upload/banner.jpg",
                "backgroundImageCloudinaryId": "artelier/banners/banner",
                "model3dUrl": null,
                "model3dPublicId": null,
                "description": null,
                "showDescription": false,
                "buttonLabel": null,
                "buttonUrl": null,
                "showButton": false
              }
            }
            """;

    public static final String BANNER_ITEM_NOT_FOUND = """
            {
              "success": false,
              "message": "Banner item not found: <uuid> in banner <uuid>"
            }
            """;

    public static final String POSITION_MOVE = """
            {
              "newOrder": 2
            }
            """;

    public static final String INSERTION_ORDER_OUT_OF_RANGE = """
            {
              "success": false,
              "message": "Insertion order must be between 1 and 4"
            }
            """;

    // =========================================================
    // Categories
    // =========================================================

    public static final String CATEGORY_LIST = """
            {
              "success": true,
              "message": "Categories fetched",
              "data": [
                {
                  "id": "bb0e8400-e29b-41d4-a716-446655440006",
                  "name": "Ceramics",
                  "slug": "ceramics",
                  "description": "Handmade ceramic products including mugs and bowls"
                },
                {
                  "id": "cc0e8400-e29b-41d4-a716-446655440007",
                  "name": "Jewelry",
                  "slug": "jewelry",
                  "description": "Handcrafted necklaces, rings and bracelets"
                }
              ]
            }
            """;

    public static final String CATEGORY_REQUEST = """
            {
              "name": "Ceramics",
              "slug": "ceramics",
              "description": "Handmade ceramic products including mugs and bowls"
            }
            """;

    public static final String CATEGORY_REQUEST_UPDATE = """
            {
              "name": "Ceramics & Pottery",
              "slug": "ceramics-pottery",
              "description": "Handmade ceramic and pottery products"
            }
            """;

    public static final String CATEGORY_CREATED = """
            {
              "success": true,
              "message": "Category created",
              "data": {
                "id": "bb0e8400-e29b-41d4-a716-446655440006",
                "name": "Ceramics",
                "slug": "ceramics",
                "description": "Handmade ceramic products including mugs and bowls"
              }
            }
            """;

    public static final String CATEGORY_UPDATED = """
            {
              "success": true,
              "message": "Category updated",
              "data": {
                "id": "bb0e8400-e29b-41d4-a716-446655440006",
                "name": "Ceramics & Pottery",
                "slug": "ceramics-pottery",
                "description": "Handmade ceramic and pottery products"
              }
            }
            """;

    public static final String CATEGORY_DELETED = """
            {
              "success": true,
              "message": "Category deleted",
              "data": null
            }
            """;

    public static final String CATEGORY_NOT_FOUND = """
            {
              "success": false,
              "message": "Category not found: <uuid>"
            }
            """;

    public static final String SLUG_CONFLICT = """
            {
              "success": false,
              "message": "Slug already in use: <slug>"
            }
            """;

    public static final String CATEGORY_HAS_PRODUCTS = """
            {
              "success": false,
              "message": "Cannot delete category <uuid>: <n> product(s) are still associated with it"
            }
            """;

    // =========================================================
    // Products
    // =========================================================

    public static final String PRODUCT_PAGE = """
            {
              "success": true,
              "message": "Products retrieved",
              "data": {
                "content": [
                  {
                    "id": "550e8400-e29b-41d4-a716-446655440100",
                    "category": {
                      "id": "bb0e8400-e29b-41d4-a716-446655440006",
                      "name": "Ceramics",
                      "slug": "ceramics"
                    },
                    "name": "Handmade Ceramic Mug",
                    "slug": "handmade-ceramic-mug",
                    "price": 45000.00,
                    "stockType": "AVAILABLE",
                    "stockQuantity": 10,
                    "isCustomOrder": false,
                    "isActive": true,
                    "createdAt": "2026-01-15T10:30:00Z",
                    "images": []
                  }
                ],
                "totalElements": 1,
                "totalPages": 1,
                "first": true,
                "last": true,
                "numberOfElements": 1,
                "empty": false
              }
            }
            """;

    public static final String PRODUCT_DETAIL = """
            {
              "success": true,
              "message": "Product retrieved",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440100",
                "category": {
                  "id": "bb0e8400-e29b-41d4-a716-446655440006",
                  "name": "Ceramics",
                  "slug": "ceramics"
                },
                "name": "Handmade Ceramic Mug",
                "slug": "handmade-ceramic-mug",
                "price": 45000.00,
                "stockType": "AVAILABLE",
                "stockQuantity": 10,
                "isCustomOrder": false,
                "isActive": true,
                "createdAt": "2026-01-15T10:30:00Z",
                "images": []
              }
            }
            """;

    public static final String PRODUCT_TOGGLED = """
            {
              "success": true,
              "message": "Product visibility updated",
              "data": {
                "id": "550e8400-e29b-41d4-a716-446655440100",
                "name": "Handmade Ceramic Mug",
                "slug": "handmade-ceramic-mug",
                "price": 45000.00,
                "isActive": false
              }
            }
            """;

    public static final String PRODUCT_NOT_FOUND = """
            {
              "success": false,
              "message": "Product not found"
            }
            """;

    // =========================================================
    // Reviews
    // =========================================================

    public static final String REVIEW_CREATED = """
            {
              "success": true,
              "message": "Review created successfully",
              "data": {
                "id": "dd0e8400-e29b-41d4-a716-446655440008",
                "userId": "550e8400-e29b-41d4-a716-446655440000",
                "username": "johndoe",
                "productId": "550e8400-e29b-41d4-a716-446655440100",
                "rating": 5,
                "comment": "Excellent product and great quality.",
                "createdAt": "2026-12-05T18:00:00Z",
                "updatedAt": "2026-12-05T18:00:00Z"
              }
            }
            """;

    public static final String REVIEW_UPDATED = """
            {
              "success": true,
              "message": "Review updated successfully",
              "data": {
                "id": "dd0e8400-e29b-41d4-a716-446655440008",
                "userId": "550e8400-e29b-41d4-a716-446655440000",
                "username": "johndoe",
                "productId": "550e8400-e29b-41d4-a716-446655440100",
                "rating": 4,
                "comment": "Updated comment after a week of use.",
                "createdAt": "2026-12-05T18:00:00Z",
                "updatedAt": "2026-12-05T19:00:00Z"
              }
            }
            """;

    public static final String REVIEW_DELETED = """
            {
              "success": true,
              "message": "Review deleted successfully",
              "data": null
            }
            """;

    // =========================================================
    // Stats (admin dashboard)
    // =========================================================

    public static final String STATS_DASHBOARD = """
            {
              "success": true,
              "message": "Statistics retrieved",
              "data": {
                "totalSalesThisMonth": 1850000.00,
                "pendingOrders": 8,
                "activeProducts": 42,
                "topSellingProduct": {
                  "id": "550e8400-e29b-41d4-a716-446655440100",
                  "name": "Handmade Ceramic Mug",
                  "totalSold": 125
                }
              }
            }
            """;

    public static final String STATS_EMPTY = """
            {
              "success": true,
              "message": "Statistics retrieved",
              "data": {
                "totalSalesThisMonth": 0,
                "pendingOrders": 0,
                "activeProducts": 12,
                "topSellingProduct": null
              }
            }
            """;

    public static final String GOOGLE_AUTH_INVALID_TOKEN = """
            {
              "success": false,
              "message": "Invalid or unverified Google ID token"
            }
            """;

    public static final String REVIEW_PAGE = """
        {
          "success": true,
          "message": "Reviews retrieved successfully",
          "data": {
            "content": [
              {
                "id": "dd0e8400-e29b-41d4-a716-446655440008",
                "userId": "550e8400-e29b-41d4-a716-446655440000",
                "username": "johndoe",
                "productId": "550e8400-e29b-41d4-a716-446655440100",
                "rating": 5,
                "comment": "Excellent product and great quality.",
                "createdAt": "2026-12-05T18:00:00Z",
                "updatedAt": "2026-12-05T18:00:00Z"
              }
            ],
            "totalElements": 1,
            "totalPages": 1,
            "first": true,
            "last": true,
            "numberOfElements": 1,
            "empty": false
          }
        }
        """;

    public static final String REVIEW_SUMMARY = """
        {
          "success": true,
          "message": "Review summary retrieved successfully",
          "data": {
            "averageRating": 4.5,
            "reviewCount": 12
          }
        }
        """;

    private SwaggerExamples() {
    }
}