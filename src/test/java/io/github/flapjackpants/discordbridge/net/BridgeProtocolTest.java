package io.github.flapjackpants.discordbridge.net;

import static org.junit.jupiter.api.Assertions.*;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class BridgeProtocolTest {
	@Test
	void negotiate() {
		assertEquals(OptionalInt.empty(), BridgeProtocol.negotiate(-1));
		assertEquals(OptionalInt.empty(), BridgeProtocol.negotiate(0));
		assertEquals(OptionalInt.empty(), BridgeProtocol.negotiate(1));
		assertEquals(OptionalInt.empty(), BridgeProtocol.negotiate(2));
		assertEquals(OptionalInt.empty(), BridgeProtocol.negotiate(3));
		assertEquals(4, BridgeProtocol.negotiate(4).getAsInt());
		assertEquals(4, BridgeProtocol.negotiate(99).getAsInt());
	}
}
