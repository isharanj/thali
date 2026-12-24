package com.thali.config;

import java.util.List;

/**
 * The restaurants and dishes {@link DemoDataSeeder} puts into an empty database: plain data, kept apart from the code that saves it.
 * {@code photo} and {@code cover} are file names (without ".jpg") in static/images/food and static/images/covers.
 */
final class DemoMenus {

    record Dish(String name, String description, String price, boolean vegetarian, String photo) {
    }

    record Menu(String category, List<Dish> dishes) {
    }

    record Place(String name, String cuisine, String description, String address, String phone,
                 String deliveryFee, String minOrder, String latitude, String longitude, String cover, List<Menu> menus) {
    }

    static final List<Place> PLACES = List.of(
        new Place("Spice Route", "North Indian", "Slow-cooked curries and fresh tandoor breads.", "12 MG Road, Camp", "020 5550 0101",
            "30.00", "150.00", "18.5167", "73.8786", "butter-chicken", List.of(
                new Menu("Starters", List.of(
                    new Dish("Paneer Tikka", "Smoky tandoori paneer with peppers and onion", "240.00", true, "paneer-tikka"),
                    new Dish("Chicken Seekh Kebab", "Minced chicken skewers with fresh coriander", "280.00", false, "chicken-seekh-kebab"),
                    new Dish("Hara Bhara Kebab", "Spinach and green pea patties, mint chutney", "200.00", true, "hara-bhara-kebab"),
                    new Dish("Tandoori Chicken", "Half chicken, charred and juicy", "320.00", false, "tandoori-chicken"))),
                new Menu("Mains", List.of(
                    new Dish("Dal Makhani", "Black lentils simmered overnight", "230.00", true, "dal-makhani"),
                    new Dish("Butter Chicken", "Creamy tomato gravy", "320.00", false, "butter-chicken"),
                    new Dish("Palak Paneer", "Cottage cheese in spinach gravy", "260.00", true, "palak-paneer"),
                    new Dish("Garlic Naan", "Fresh from the tandoor", "60.00", true, "garlic-naan"))))),
        new Place("Dosa Junction", "South Indian", "Crisp dosas and soft idlis, all vegetarian.", "5 FC Road, Deccan", "020 5550 0102",
            "20.00", "100.00", "18.5196", "73.8409", "masala-dosa", List.of(
                new Menu("Dosas", List.of(
                    new Dish("Masala Dosa", "Potato filling, coconut chutney", "120.00", true, "masala-dosa"),
                    new Dish("Ghee Roast Dosa", "Extra crisp, with a vada and three chutneys", "150.00", true, "ghee-roast-dosa"),
                    new Dish("Rava Dosa", "Lacy semolina dosa", "130.00", true, "rava-dosa"),
                    new Dish("Ginger Rava Dosa", "Semolina dosa with ginger chutney", "140.00", true, "ginger-rava-dosa"))),
                new Menu("Sides and sweets", List.of(
                    new Dish("Idli Sambar", "Soft steamed idlis", "90.00", true, "idli-sambar"),
                    new Dish("Medu Vada", "Two crisp lentil doughnuts", "90.00", true, "medu-vada"),
                    new Dish("Filter Coffee", "Strong and frothy, in a steel tumbler", "50.00", true, "filter-coffee"),
                    new Dish("Kesari Bath", "Sweet semolina with saffron", "70.00", true, "kesari-bath"))))),
        new Place("Pizza Piazza", "Italian", "Wood-fired pizzas and pastas.", "88 Koregaon Park Lane", "020 5550 0103",
            "40.00", "250.00", "18.5362", "73.8938", "margherita", List.of(
                new Menu("Pizzas", List.of(
                    new Dish("Margherita Pizza", "Tomato, mozzarella, basil", "299.00", true, "margherita"),
                    new Dish("Farmhouse Pizza", "Mushrooms, peppers and olives", "379.00", true, "farmhouse-pizza"),
                    new Dish("Pepperoni Pizza", "Spicy pepperoni, extra cheese", "429.00", false, "pepperoni-pizza"),
                    new Dish("Spinach Chicken Pizza", "Chicken, spinach and tomato", "419.00", false, "spinach-chicken-pizza"))),
                new Menu("Pasta and sides", List.of(
                    new Dish("Mac and Cheese", "Baked until golden on top", "269.00", true, "mac-and-cheese"),
                    new Dish("Fettuccine Alfredo", "Creamy white sauce, garlic toast", "329.00", true, "fettuccine-alfredo"),
                    new Dish("Garlic Bread", "Buttery and crisp", "149.00", true, "garlic-bread"),
                    new Dish("Tiramisu", "Classic coffee dessert", "189.00", true, "tiramisu"))))),
        new Place("Wok This Way", "Chinese", "Indo-Chinese street favourites.", "21 Baner Road", "020 5550 0104",
            "35.00", "180.00", "18.5590", "73.7868", "hakka-noodles", List.of(
                new Menu("Starters", List.of(
                    new Dish("Gobi Manchurian", "Crisp cauliflower in garlic sauce", "190.00", true, "veg-manchurian"),
                    new Dish("Chilli Chicken", "Dry, with peppers", "249.00", false, "chilli-chicken"),
                    new Dish("Spring Rolls", "Three crunchy vegetable rolls", "170.00", true, "spring-rolls"),
                    new Dish("Honey Chilli Potato", "Sweet, sticky and spicy", "180.00", true, "honey-chilli-potato"))),
                new Menu("Rice and noodles", List.of(
                    new Dish("Hakka Noodles", "Wok-tossed with vegetables", "180.00", true, "hakka-noodles"),
                    new Dish("Mixed Schezwan Fried Rice", "Fiery, with chicken and egg", "240.00", false, "schezwan-fried-rice"),
                    new Dish("Chicken Fried Rice", "With egg and spring onion", "230.00", false, "chicken-fried-rice"),
                    new Dish("Hot and Sour Soup", "Pepper-forward classic", "140.00", true, "hot-and-sour-soup"))))),
        new Place("Biryani House", "Biryani", "Dum biryani sealed and cooked in the handi.", "3 Kondhwa Road", "020 5550 0105",
            "25.00", "200.00", "18.4659", "73.8800", "chicken-biryani", List.of(
                new Menu("Biryani", List.of(
                    new Dish("Hyderabadi Chicken Biryani", "Layered with saffron rice", "299.00", false, "chicken-biryani"),
                    new Dish("Mutton Biryani", "Slow-cooked on the bone, gravy on the side", "389.00", false, "mutton-biryani"),
                    new Dish("Egg Biryani", "With boiled egg and lemon", "229.00", false, "egg-biryani"),
                    new Dish("Achari Biryani", "Vegetables in pickle spices", "229.00", true, "achari-biryani"))),
                new Menu("Sides and drinks", List.of(
                    new Dish("Mirchi ka Salan", "Peanut and sesame chilli gravy", "99.00", true, "mirchi-ka-salan"),
                    new Dish("Raita", "Cooling curd with roasted cumin", "60.00", true, "raita"),
                    new Dish("Double ka Meetha", "Hyderabadi bread pudding", "120.00", true, "double-ka-meetha"),
                    new Dish("Masala Chaas", "Spiced buttermilk", "50.00", true, "masala-chaas"))))),
        new Place("Burger Barn", "Burgers", "Soft buns, crisp patties and proper milkshakes.", "14 Law College Road", "020 5550 0106",
            "30.00", "150.00", "18.5130", "73.8290", "cheese-burger", List.of(
                new Menu("Burgers", List.of(
                    new Dish("Halloumi Burger", "Grilled cheese, slaw and lettuce", "199.00", true, "veg-burger"),
                    new Dish("Crispy Chicken Burger", "Buttermilk-fried chicken, tomato, mayo", "229.00", false, "chicken-burger"),
                    new Dish("Classic Cheeseburger", "Grilled patty, melted cheddar, fries", "259.00", false, "cheese-burger"),
                    new Dish("Chicken Nuggets", "Eight pieces with a dip", "179.00", false, "chicken-nuggets"))),
                new Menu("Sides and shakes", List.of(
                    new Dish("French Fries", "Salted and hot", "99.00", true, "french-fries"),
                    new Dish("Potato Wedges", "Skin on, with sweet chilli dip", "129.00", true, "potato-wedges"),
                    new Dish("Chocolate Milkshake", "Topped with whipped cream", "159.00", true, "chocolate-milkshake"),
                    new Dish("Iced Coffee", "Sweet, milky and cold", "119.00", true, "cold-coffee"))))),
        new Place("Mithai Mahal", "Desserts", "Indian sweets and bakes, made fresh each morning.", "7 Laxmi Road", "020 5550 0107",
            "20.00", "120.00", "18.5140", "73.8480", "red-velvet-cake", List.of(
                new Menu("Indian sweets", List.of(
                    new Dish("Gulab Jamun", "Three, warm, in cardamom syrup", "90.00", true, "gulab-jamun"),
                    new Dish("Rasmalai", "Soft paneer discs in saffron milk", "130.00", true, "rasmalai"),
                    new Dish("Jalebi", "Crisp spirals, straight from the syrup", "80.00", true, "jalebi"),
                    new Dish("Matka Kulfi", "Frozen in a clay pot", "90.00", true, "kulfi"))),
                new Menu("Cakes and puddings", List.of(
                    new Dish("Red Velvet Cake", "A thick slice with cream cheese frosting", "180.00", true, "red-velvet-cake"),
                    new Dish("Apple Cheesecake", "Baked, with caramel apple", "210.00", true, "cheesecake"),
                    new Dish("Brownie with Cherries", "Dark chocolate and sour cherries", "150.00", true, "chocolate-brownie"),
                    new Dish("Kheer", "Rice pudding with pistachio", "100.00", true, "kheer"))))),
        new Place("Chaat Gali", "Street Food", "The snacks you would queue for, without the queue.", "2 Tilak Road, Sadashiv Peth", "020 5550 0108",
            "15.00", "80.00", "18.5080", "73.8500", "pav-bhaji", List.of(
                new Menu("Chaat", List.of(
                    new Dish("Pani Puri", "Six, with mint and tamarind water", "60.00", true, "pani-puri"),
                    new Dish("Bhel Puri", "Puffed rice, sev and chutneys", "70.00", true, "bhel-puri"),
                    new Dish("Dahi Puri", "Topped with sweet curd and sev", "80.00", true, "dahi-puri"),
                    new Dish("Samosa", "Two, with green chutney", "50.00", true, "samosa"))),
                new Menu("Hot plates", List.of(
                    new Dish("Vada Pav", "Potato fritter in a soft bun", "40.00", true, "vada-pav"),
                    new Dish("Pav Bhaji", "Buttery mashed vegetables, two buns", "130.00", true, "pav-bhaji"),
                    new Dish("Chole Bhature", "Spiced chickpeas, fried bread", "150.00", true, "chole-bhature"),
                    new Dish("Sweet Lassi", "Thick, chilled curd drink", "70.00", true, "sweet-lassi"))))),
        new Place("Roll Republic", "Rolls and Wraps", "Hand-held dinners, rolled to order.", "31 Viman Nagar Main Road", "020 5550 0109",
            "25.00", "120.00", "18.5679", "73.9143", "aloo-corn-frankie", List.of(
                new Menu("Rolls", List.of(
                    new Dish("Chicken Kathi Roll", "Tandoori chicken and onion in a paratha", "170.00", false, "chicken-kathi-roll"),
                    new Dish("Aloo Corn Frankie Roll", "Spiced potato and sweetcorn", "130.00", true, "aloo-corn-frankie"),
                    new Dish("Chicken Egg Roll", "Kolkata style, with a layer of egg", "160.00", false, "egg-roll"),
                    new Dish("Shawarma Pita", "Spiced meat, garlic sauce", "190.00", false, "chicken-shawarma"))),
                new Menu("On the side", List.of(
                    new Dish("Falafel Pita", "Crisp falafel, salad and tahini", "160.00", true, "falafel-wrap"),
                    new Dish("Hummus Plate", "With chickpeas and olive oil", "150.00", true, "hummus-pita"),
                    new Dish("Steamed Momos", "Vegetable dumplings, hot dip", "140.00", true, "veg-momos"),
                    new Dish("Mint Lemonade", "Lime, mint and soda", "90.00", true, "mint-lemonade"))))),
        new Place("Green Bowl", "Healthy", "Salads, toasts and juices that still fill you up.", "9 North Main Road, Koregaon Park", "020 5550 0110",
            "35.00", "200.00", "18.5390", "73.8990", "buddha-bowl", List.of(
                new Menu("Bowls and salads", List.of(
                    new Dish("Buddha Bowl", "Edamame, cabbage, carrot and tofu", "280.00", true, "buddha-bowl"),
                    new Dish("Greek Salad", "Feta, olives, tomato and cucumber", "240.00", true, "greek-salad"),
                    new Dish("Caesar Salad", "Romaine, croutons and parmesan", "250.00", true, "caesar-salad"),
                    new Dish("Banana and Strawberry Bowl", "Fresh fruit, nothing added", "160.00", true, "fruit-bowl"))),
                new Menu("Toasts and drinks", List.of(
                    new Dish("Avocado Toast", "On sourdough with tomato salsa", "260.00", true, "avocado-toast"),
                    new Dish("Grilled Chicken Sandwich", "Toasted, with herbs and cheese", "220.00", false, "grilled-sandwich"),
                    new Dish("Strawberry Smoothie", "Blended with yoghurt", "170.00", true, "berry-smoothie"),
                    new Dish("Fresh Orange Juice", "Squeezed when you order", "120.00", true, "orange-juice"))))));

    private DemoMenus() {
    }
}
