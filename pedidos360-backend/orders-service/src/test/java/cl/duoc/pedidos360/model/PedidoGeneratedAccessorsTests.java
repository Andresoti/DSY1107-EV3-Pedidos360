package cl.duoc.pedidos360.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

class PedidoGeneratedAccessorsTests {
    @Test
    void lombokGeneratesTheEntityConstructorAndBeanAccessors() {
        var pedido = new Pedido(1L, "Ana", "Book", 2, "CREATED");

        assertEquals(1L, pedido.getId());
        assertEquals("Ana", pedido.getCliente());
        assertEquals("Book", pedido.getProducto());
        assertEquals(2, pedido.getCantidad());
        assertEquals("CREATED", pedido.getEstado());

        pedido.setEstado("PROCESSED");
        assertEquals("PROCESSED", pedido.getEstado());
    }
}
